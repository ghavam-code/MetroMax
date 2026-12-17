"""Import files exported by the app ("metromax.export.v1") into the master database.

Nothing here decides which station a cell belongs to; it only stores raw,
sanity-checked observations. Interpretation happens in labeling.py/promote.py.
"""

import gzip
import hashlib
import json
import shutil
import sqlite3
import time
import zlib
from dataclasses import dataclass, field
from pathlib import Path

from . import paths
from .db import transaction
from .intake_validation import validate_document, valid_session_id

FORMAT = "metromax.export.v1"
# Exports made before the rename (1.1.42 and older) still carry the old format id; they stay importable.
ACCEPTED_FORMATS = {FORMAT, "metroyab.export.v1"}
# Inclusive CID, physical code (BSIC/PSC/PCI), channel bounds. Android uses WCDMA for UMTS.
CELL_LIMITS = {"GSM": (65535, 63, 1023), "WCDMA": (268435455, 511, 16383),
               "LTE": (268435455, 503, 262143), "NR": (68719476735, 1007, 3279165)}
RATS = frozenset(CELL_LIMITS)
MOTIONS = {"STILL", "MOVING", "UNKNOWN"}
MARK_KINDS = {"arrived", "confirm_yes", "confirm_no"}

# Plausible ranges; anything outside is dropped as corrupt or forged.
RSRP_RANGE = (-156, -31)
EARLIEST_MS = 1_700_000_000_000          # Nov 2023, well before the app existed
MAX_SESSION_MS = 6 * 3600 * 1000
# Phone clocks are not in sync with this PC; only reject clearly future-dated data.
CLOCK_SKEW_MS = 24 * 3600 * 1000


@dataclass
class ImportResult:
    file: str
    status: str                           # 'imported' | 'duplicate' | 'rejected'
    sessions: int = 0
    scans: int = 0
    cells: int = 0
    marks: int = 0
    events: int = 0
    skipped: dict[str, int] = field(default_factory=dict)

    def skip(self, reason: str) -> None:
        self.skipped[reason] = self.skipped.get(reason, 0) + 1



def _clean_gps(gps) -> tuple:
    """(lat, lon, acc, speed, age_ms) of a scan's GPS fix; all None when absent or implausible."""
    if not isinstance(gps, dict):
        return (None,) * 5
    lat, lon, acc = gps.get("lat"), gps.get("lon"), gps.get("acc")
    if not all(isinstance(v, (int, float)) for v in (lat, lon, acc)) or not (-90 <= lat <= 90 and -180 <= lon <= 180) or acc < 0:
        return (None,) * 5
    speed = gps.get("speed") if isinstance(gps.get("speed"), (int, float)) else None
    age = gps.get("age_ms") if isinstance(gps.get("age_ms"), int) else None
    return float(lat), float(lon), float(acc), speed, age

def _read(path: Path) -> tuple[bytes, object]:
    raw = path.read_bytes()
    text = gzip.decompress(raw) if raw[:2] == b"\x1f\x8b" else raw
    return raw, json.loads(text)


def _int_or_none(v):
    return v if isinstance(v, int) and not isinstance(v, bool) else None


def _clean_cell(c: dict) -> dict | None:
    mcc, mnc, rat = str(c.get("mcc", "")), str(c.get("mnc", "")), c.get("rat")
    if rat == "UMTS":
        rat = "WCDMA"
    if not (mcc.isascii() and mnc.isascii() and mcc.isdigit() and len(mcc) == 3 and mnc.isdigit() and len(mnc) in (2, 3) and rat in RATS):
        return None
    def bounded(key, maximum):
        value = _int_or_none(c.get(key))
        if value is None or value in (2147483647, 9223372036854775807):
            return None
        return value if 0 <= value <= maximum else None

    cid, pci, arfcn = (bounded(k, limit) for k, limit in zip(("cid", "pci", "arfcn"), CELL_LIMITS[rat]))
    if cid is None and (pci is None or arfcn is None):
        return None
    rsrp = _int_or_none(c.get("rsrp"))
    if rsrp is not None and not RSRP_RANGE[0] <= rsrp <= RSRP_RANGE[1]:
        rsrp = None
    return {
        "slot": _int_or_none(c.get("slot")) or 0, "mcc": mcc, "mnc": mnc, "rat": rat,
        "registered": 1 if c.get("reg") else 0, "area_code": _int_or_none(c.get("area")),
        "cid": cid, "pci": pci, "arfcn": arfcn, "rsrp": rsrp, "rsrq": _int_or_none(c.get("rsrq")),
    }


def import_file(conn: sqlite3.Connection, path: Path) -> ImportResult:
    result = ImportResult(file=path.name, status="rejected")
    try:
        raw, doc = _read(path)
    except (OSError, EOFError, ValueError, RecursionError, zlib.error) as exc:
        result.skip(f"unreadable: {exc}")
        return result
    try:
        doc = validate_document(doc)
    except ValueError as exc:
        result.skip(str(exc))
        return result
    if doc.get("format") not in ACCEPTED_FORMATS:
        result.skip(f"format {doc.get('format')!r}")
        return result
    device = doc.get("device") or {}
    device_hash = str(device.get("id", "")).strip()
    if not 8 <= len(device_hash) <= 64:
        result.skip("missing device id")
        return result

    sha = hashlib.sha256(raw).hexdigest()
    if conn.execute("SELECT 1 FROM import_batch WHERE sha256 = ?", (sha,)).fetchone():
        result.status = "duplicate"
        return result

    known_stations = {r[0] for r in conn.execute("SELECT id FROM station")}
    known_lines = {r[0] for r in conn.execute("SELECT id FROM line")}
    now = int(time.time() * 1000)
    latest = now + CLOCK_SKEW_MS

    with transaction(conn):
        conn.execute(
            """INSERT INTO device (hash, model, first_seen, last_seen) VALUES (?, ?, ?, ?)
               ON CONFLICT(hash) DO UPDATE SET last_seen = excluded.last_seen,
                   model = COALESCE(excluded.model, device.model)""",
            (device_hash, device.get("model"), now, now),
        )
        role = conn.execute("SELECT role FROM device WHERE hash = ?", (device_hash,)).fetchone()[0]
        batch_id = conn.execute(
            "INSERT INTO import_batch (file_name, sha256, imported_at, device_hash, app_version, format) "
            "VALUES (?, ?, ?, ?, ?, ?)",
            (path.name, sha, now, device_hash, doc.get("app_version"), doc["format"]),
        ).lastrowid
        if role == "blocked":
            result.status = "imported"
            result.skip("device blocked")
            return result

        for s in doc.get("sessions") or []:
            sid = s.get("id")
            if not valid_session_id(sid):
                result.skip("invalid session id")
                continue
            started = _int_or_none(s.get("started_at"))
            ended = _int_or_none(s.get("ended_at"))
            if started is None or started < EARLIEST_MS or started > latest:
                result.skip("bad session")
                continue
            if conn.execute("SELECT 1 FROM session WHERE id = ?", (sid,)).fetchone():
                result.skip("session already imported")
                continue
            limit = min(latest, (ended or started + MAX_SESSION_MS) + 60_000)
            conn.execute(
                "INSERT INTO session (id, device_hash, batch_id, mode, started_at, ended_at) VALUES (?, ?, ?, ?, ?, ?)",
                (sid, device_hash, batch_id, s.get("mode") if s.get("mode") in ("survey", "trip") else "trip",
                 started, ended),
            )
            result.sessions += 1

            # Keep full street radio in the original recording, outside the metro training tables.
            raw_only = {e.get("t") for e in s.get("events") or []
                        if e.get("type") == "detection_v1" and str(e.get("detail")).startswith("raw_only=true ")}
            for scan in s.get("scans") or []:
                t = _int_or_none(scan.get("t"))
                if t is None or not started - 60_000 <= t <= limit:
                    result.skip("scan outside session")
                    continue
                # Scans without any cell are kept: they show where coverage ends (and tell a
                # dead zone apart from a phone that stopped scanning).
                cells = []
                for raw_cell in scan.get("cells") or []:
                    if t in raw_only:
                        result.skip("diagnostic cell")
                        continue
                    clean = _clean_cell(raw_cell)
                    if clean is None:
                        result.skip("invalid cell identity")
                    else:
                        cells.append(clean)
                pressure = scan.get("pressure")
                pressure = float(pressure) if isinstance(pressure, (int, float)) and 300 < pressure < 1100 else None
                level = scan.get("motion_level")
                level = float(level) if isinstance(level, (int, float)) and 0 <= level < 100 else None
                motion = scan.get("motion") if scan.get("motion") in MOTIONS else "UNKNOWN"
                est = _int_or_none(scan.get("est_station_id"))
                est = est if est in known_stations else None
                est_p = scan.get("est_p") if est is not None and isinstance(scan.get("est_p"), (int, float)) else None
                est_line = scan.get("est_line_id") if scan.get("est_line_id") in known_lines else None
                gps = _clean_gps(scan.get("gps"))
                cur = conn.execute(
                    "INSERT OR IGNORE INTO scan (session_id, t, motion, motion_level, pressure, est_station_id, est_p, est_line_id, "
                    "gps_lat, gps_lon, gps_acc, gps_speed, gps_age_ms) "
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    (sid, t, motion, level, pressure, est, est_p, est_line, *gps),
                )
                if cur.rowcount == 0:
                    result.skip("duplicate scan")
                    continue
                conn.executemany(
                    "INSERT INTO scan_cell (scan_id, slot, mcc, mnc, rat, registered, area_code, cid, pci, arfcn, rsrp, rsrq) "
                    "VALUES (:scan_id, :slot, :mcc, :mnc, :rat, :registered, :area_code, :cid, :pci, :arfcn, :rsrp, :rsrq)",
                    [{**c, "scan_id": cur.lastrowid} for c in cells],
                )
                result.scans += 1
                result.cells += len(cells)

            for ev in s.get("events") or []:
                t, typ = _int_or_none(ev.get("t")), ev.get("type")
                if t is None or not isinstance(typ, str) or not typ or len(typ) > 40:
                    result.skip("bad event")
                    continue
                station = _int_or_none(ev.get("station_id"))
                value = ev.get("value") if isinstance(ev.get("value"), (int, float)) else None
                detail = ev.get("detail") if isinstance(ev.get("detail"), str) else None
                conn.execute(
                    "INSERT INTO session_event (session_id, t, type, station_id, line_id, value, detail) "
                    "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    (sid, t, typ, station if station in known_stations else None,
                     ev.get("line_id") if ev.get("line_id") in known_lines else None, value,
                     detail[:500] if detail else None),
                )
                result.events += 1

            for mark in s.get("marks") or []:
                t, station = _int_or_none(mark.get("t")), _int_or_none(mark.get("station_id"))
                if t is None or station not in known_stations or mark.get("kind") not in MARK_KINDS:
                    result.skip("bad mark")
                    continue
                line = mark.get("line_id") if mark.get("line_id") in known_lines else None
                mark_row = conn.execute("INSERT OR IGNORE INTO mark (session_id, t, station_id, kind, line_id) VALUES (?, ?, ?, ?, ?)",
                             (sid, t, station, mark["kind"], line))
                if mark_row.rowcount:
                    result.marks += 1
                else:
                    result.skip("duplicate mark")

    result.status = "imported"
    return result


def import_incoming(conn: sqlite3.Connection, incoming: Path = paths.INCOMING,
                    processed: Path = paths.PROCESSED) -> list[ImportResult]:
    """Import valid exports in order, leaving rejected files in place for review."""
    results = []
    files = sorted(p for p in incoming.glob("*") if p.suffix in (".json", ".gz")) if incoming.exists() else []
    for path in files:
        result = import_file(conn, path)
        results.append(result)
        if result.status in ("imported", "duplicate"):
            processed.mkdir(parents=True, exist_ok=True)
            shutil.move(str(path), processed / path.name)
    return results
