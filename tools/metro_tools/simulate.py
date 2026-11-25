"""Simulated rides, for testing the engine without a phone and without a metro.

A ride is built from the official timetable (when each train reaches each station) and from what the master database
knows about the cells (which cells are heard at which station). From them it produces exactly what the app would have
exported: a scan every 3 seconds with the cells a phone would hear, ready for `ReplayTest`
(`-Dmetromax.rides=data/simulated`) and `RideReplayTest`. Noise (dropped scans, cells nobody knows, weak signal) can
be added, and the same seed always gives the same ride.

    python -m metro_tools simulate                       # the longest weekday pattern, a clean ride
    python -m metro_tools simulate --noise 0.2 --seed 7  # with dropped scans and unknown cells
    python -m metro_tools simulate --pattern 5 --count 3 # three rides of timetable pattern 5

The truth (which station at which second) is written into the file as marks, so a replay with
`-Dmetromax.flips=1` prints the engine's station next to it.
"""

from __future__ import annotations

import json
import random
import sqlite3
import uuid
from dataclasses import dataclass
from pathlib import Path

from . import paths

SCAN_EVERY_MS = 3_000
DWELL_S = 30                      # how long a train stands in a station
UNKNOWN_CID_BASE = 90_000_000     # cell ids that no database knows


@dataclass(frozen=True)
class Stop:
    station_id: int
    arrive_s: int                 # seconds after the trip's first departure
    depart_s: int


@dataclass(frozen=True)
class CellChoice:
    mcc: str
    mnc: str
    rat: str
    cid: int
    weight: float
    pci: int | None
    arfcn: int | None
    rsrp: float | None


def stops_of(offsets: list[tuple[int, int]], dwell_s: int = DWELL_S) -> list[Stop]:
    """[(station_id, seconds after the first station)] -> stops; the train stands [dwell_s] in each but the ends."""
    stops = []
    for i, (station, offset) in enumerate(offsets):
        first, last = i == 0, i == len(offsets) - 1
        stops.append(Stop(station, offset, offset if last else offset + (0 if first else dwell_s)))
    # A stop cannot last longer than the gap to the next arrival.
    fixed = []
    for i, s in enumerate(stops):
        nxt = stops[i + 1].arrive_s if i + 1 < len(stops) else s.depart_s
        fixed.append(Stop(s.station_id, s.arrive_s, min(s.depart_s, max(s.arrive_s, nxt - 1))))
    return fixed


def position_at(stops: list[Stop], t_s: float) -> tuple[int, int | None, float]:
    """Where the train is at [t_s]: (station it is at or has just left, next station or None, 0..1 of the way to it)."""
    for i, s in enumerate(stops):
        if t_s <= s.depart_s:
            return s.station_id, None, 0.0
        if i + 1 < len(stops) and t_s < stops[i + 1].arrive_s:
            nxt = stops[i + 1]
            span = max(1, nxt.arrive_s - s.depart_s)
            return s.station_id, nxt.station_id, (t_s - s.depart_s) / span
    return stops[-1].station_id, None, 0.0


def heard_cells(
    here: int, ahead: int | None, fraction: float, knowledge: dict[int, list[CellChoice]],
    rng: random.Random, unmapped: frozenset[int] = frozenset(), slot: int = 0,
) -> list[dict]:
    """
    The cells a phone hears: the serving cell of the nearer station and a neighbour of the other. A station in [unmapped]
    (or one the database knows nothing about) is served by a cell nobody has mapped; that cell stays the same all the time
    the phone is near the station, as in real life.
    """
    near, far = (here, ahead) if ahead is None or fraction < 0.5 else (ahead, here)
    cells: list[dict] = []
    serving = _pick(knowledge.get(near, []), rng)
    if serving is not None and near not in unmapped:
        cells.append(_export_cell(serving, slot, True, rng))
    else:
        cells.append(_unknown_cell(near, slot, rng))
    if far is not None and far != near:
        other = _pick(knowledge.get(far, []), rng)
        if other is not None and rng.random() < 0.6:
            cells.append(_export_cell(other, slot, False, rng))
    return cells


def _pick(options: list[CellChoice], rng: random.Random) -> CellChoice | None:
    if not options:
        return None
    return rng.choices(options, weights=[max(o.weight, 0.01) for o in options])[0]


def _export_cell(choice: CellChoice, slot: int, serving: bool, rng: random.Random) -> dict:
    base = choice.rsrp if choice.rsrp is not None else -95.0
    rsrp = int(round(base + rng.gauss(0, 3) - (0 if serving else 8)))
    return {
        "slot": slot, "mcc": choice.mcc, "mnc": choice.mnc, "rat": choice.rat, "reg": serving,
        "cid": choice.cid, "pci": choice.pci, "arfcn": choice.arfcn, "rsrp": rsrp, "rsrq": -10,
    }


def _unknown_cell(station: int, slot: int, rng: random.Random) -> dict:
    """A cell no database knows; its id depends on the station only, so it is the same on every scan near it."""
    return {
        "slot": slot, "mcc": "432", "mnc": "11", "rat": "LTE", "reg": True, "cid": UNKNOWN_CID_BASE + station,
        "pci": station % 504, "arfcn": 1800, "rsrp": rng.randint(-120, -100), "rsrq": -14,
    }


def build_ride(
    stops: list[Stop], knowledge: dict[int, list[CellChoice]], line_id: str, start_ms: int, seed: int = 1, noise: float = 0.0,
) -> dict:
    """One export-format session for a train that follows [stops]; marks hold the truth (arrival of each station)."""
    rng = random.Random(seed)
    duration_s = stops[-1].arrive_s
    # Noise: this share (half of it) of the stations is served by a cell nobody has mapped, and some scans are lost.
    unmapped = frozenset(s.station_id for s in stops if rng.random() < noise * 0.5)
    scans, marks = [], []
    t_s = 0
    while t_s <= duration_s + DWELL_S:
        if rng.random() >= noise * 0.25:
            here, ahead, fraction = position_at(stops, t_s)
            scans.append({"t": start_ms + t_s * 1000, "motion": "UNKNOWN",
                          "cells": heard_cells(here, ahead, fraction, knowledge, rng, unmapped)})
        t_s += SCAN_EVERY_MS // 1000
    for s in stops:
        marks.append({"t": start_ms + s.arrive_s * 1000, "station_id": s.station_id, "kind": "arrived", "line_id": line_id})
    return {
        "id": str(uuid.UUID(int=rng.getrandbits(128))), "mode": "trip", "started_at": start_ms,
        "ended_at": start_ms + (duration_s + DWELL_S) * 1000, "scans": scans, "marks": marks, "events": [],
    }


def export_doc(sessions: list[dict], now_ms: int) -> dict:
    return {
        "format": "metromax.export.v1", "exported_at": now_ms, "app_version": "simulated", "reference_data_version": None,
        "device": {"id": "simulated0", "model": "simulator", "sdk": 0}, "sessions": sessions,
    }


# ---- from the master database ----

def load_knowledge(conn: sqlite3.Connection) -> dict[int, list[CellChoice]]:
    """Verified serving cells of every station, weighted by how often they were heard there."""
    knowledge: dict[int, list[CellChoice]] = {}
    for mcc, mnc, rat, cid, station, weight, pci, arfcn, rsrp in conn.execute(
        "SELECT mcc, mnc, rat, cid, station_id, weight, pci, arfcn, rsrp_avg FROM cell_station WHERE status = 'verified'"
    ):
        knowledge.setdefault(station, []).append(CellChoice(mcc, mnc, rat, cid, weight, pci, arfcn, rsrp))
    return knowledge


def load_pattern(conn: sqlite3.Connection, pattern_id: int | None) -> tuple[int, str, list[tuple[int, int]], int]:
    """(pattern id, line id, [(station, offset)], first departure second) - the longest pattern when none is named."""
    if pattern_id is None:
        pattern_id = conn.execute(
            "SELECT pattern_id FROM tt_pattern_stop GROUP BY pattern_id ORDER BY COUNT(*) DESC, pattern_id LIMIT 1").fetchone()[0]
    offsets = [(s, o) for s, o in conn.execute(
        "SELECT station_id, offset_s FROM tt_pattern_stop WHERE pattern_id = ? ORDER BY seq", (pattern_id,))]
    if not offsets:
        raise SystemExit(f"timetable pattern {pattern_id} has no stops")
    line = conn.execute("SELECT r.line_id FROM tt_pattern p JOIN route r ON r.id = p.route_id WHERE p.id = ?", (pattern_id,)).fetchone()[0]
    first = conn.execute("SELECT MIN(start_s) FROM tt_trip WHERE pattern_id = ?", (pattern_id,)).fetchone()[0] or 8 * 3600
    return pattern_id, line, offsets, first


def run(count: int, seed: int, noise: float, pattern_id: int | None, out_dir: Path | None = None) -> list[Path]:
    out_dir = out_dir or paths.DATA / "simulated"
    out_dir.mkdir(parents=True, exist_ok=True)
    with sqlite3.connect(paths.MASTER_DB) as conn:
        knowledge = load_knowledge(conn)
        pid, line, offsets, first_s = load_pattern(conn, pattern_id)
    stops = stops_of(offsets)
    written = []
    for i in range(count):
        start_ms = 1_700_000_000_000 + (first_s + i * 600) * 1000
        session = build_ride(stops, knowledge, line, start_ms, seed + i, noise)
        file = out_dir / f"simulated-p{pid}-s{seed + i}-n{int(noise * 100):02d}.json"
        file.write_text(json.dumps(export_doc([session], start_ms + (stops[-1].arrive_s + 60) * 1000), ensure_ascii=False), encoding="utf-8")
        written.append(file)
        print(f"{file.name}: {len(stops)} stations, {len(session['scans'])} scans, noise {noise}")
    return written
