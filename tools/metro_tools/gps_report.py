"""How well the GPS points at the right station near ground-level platforms, from the recorded rides (the survey
records a fix with every scan). It is the evidence for the GPS share in engine/SurfaceGps (now 60 % on the platform
falling to 40 % at 500 m).

  python -m metro_tools gps-report      ->  work/gps_report.md

Every labelled scan with a usable fix (accuracy <= 50 m, at most 10 s old) near a ground-level station is put in a
distance band from the labelled station (0-150, 150-300, 300-500 m). Per band:
  - GPS right:  the nearest ground-level station to the fix is the labelled one;
  - app right:  the station the app estimated at that scan is the labelled one;
  - accuracy:   the fixes' own reported accuracy (median).
"""

import math
import sqlite3
from statistics import median

from . import paths

BANDS = ((0, 150), (150, 300), (300, 500))
MAX_ACC_M = 50.0
MAX_AGE_MS = 10_000
OUT = paths.REPO / "work" / "gps_report.md"


def _dist(lat1, lon1, lat2, lon2) -> float:
    kx = 111_320.0 * math.cos(math.radians((lat1 + lat2) / 2))
    return math.hypot((lon2 - lon1) * kx, (lat2 - lat1) * 110_540.0)


def build(conn: sqlite3.Connection) -> dict:
    surface = {sid: (lat, lon, name) for sid, lat, lon, name in conn.execute(
        "SELECT id, lat, lon, name_fa FROM station WHERE surface = 1 AND lat IS NOT NULL")}
    rows = conn.execute(
        """SELECT s.gps_lat, s.gps_lon, s.gps_acc, s.gps_age_ms, s.est_station_id, l.station_id
           FROM scan s JOIN label l ON l.scan_id = s.id
           WHERE s.gps_lat IS NOT NULL AND l.station_id IS NOT NULL""").fetchall()
    bands = {b: {"n": 0, "gps": 0, "app": 0, "acc": []} for b in BANDS}
    per_station: dict[int, dict] = {}
    used = 0
    for lat, lon, acc, age, est, labelled in rows:
        if labelled not in surface or (acc is not None and acc > MAX_ACC_M) or (age is not None and age > MAX_AGE_MS):
            continue
        slat, slon, _ = surface[labelled]
        d = _dist(lat, lon, slat, slon)
        band = next((b for b in BANDS if b[0] <= d < b[1]), None)
        if band is None:
            continue
        nearest = min(surface, key=lambda s: _dist(lat, lon, surface[s][0], surface[s][1]))
        used += 1
        for target in (bands[band], per_station.setdefault(labelled, {b: {"n": 0, "gps": 0, "app": 0, "acc": []} for b in BANDS})[band]):
            target["n"] += 1
            target["gps"] += nearest == labelled
            target["app"] += est == labelled
            if acc is not None:
                target["acc"].append(acc)

    def pct(part, whole):
        return f"{100 * part / whole:.0f}%" if whole else "-"

    lines = ["# GPS near ground-level stations", "",
             f"Scans with a fix and a label near a ground-level station: {used} (of {len(rows)} labelled scans with a fix).", "",
             "| distance to the platform | scans | GPS right | app right | median accuracy (m) |", "|---|---|---|---|---|"]
    for b in BANDS:
        x = bands[b]
        lines.append(f"| {b[0]}-{b[1]} m | {x['n']} | {pct(x['gps'], x['n'])} | {pct(x['app'], x['n'])} | "
                     f"{median(x['acc']):.0f} |" if x["acc"] else f"| {b[0]}-{b[1]} m | {x['n']} | - | - | - |")
    lines += ["", "## Per station", "", "| station | band | scans | GPS right | app right |", "|---|---|---|---|---|"]
    for sid, data in sorted(per_station.items(), key=lambda kv: surface[kv[0]][2]):
        for b in BANDS:
            x = data[b]
            if x["n"]:
                lines.append(f"| {surface[sid][2]} | {b[0]}-{b[1]} m | {x['n']} | {pct(x['gps'], x['n'])} | {pct(x['app'], x['n'])} |")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return {"scans": used, "stations": len(per_station),
            "bands": {f"{b[0]}-{b[1]}": (bands[b]["n"], pct(bands[b]["gps"], bands[b]["n"])) for b in BANDS}}
