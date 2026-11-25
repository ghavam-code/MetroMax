"""An estimated timetable for the metros of the other cities (no official per-train sheets like Tehran's), so the map
can show their trains moving.

data/seed/cities/<slug>/service.csv gives, per line and day type, the first and last train, the headway and either the
published end-to-end time or an average speed (each row names its source; gaps are in its note). From it every route
gets one pattern per day type: the offsets follow each hop's drawn course length at the line's average speed, and a
train leaves each end every headway from first to last. These are estimates and are kept apart from Tehran's
official patterns (source = "estimate:<slug>"), so the Tehran pattern count (59) is unchanged.
"""

import csv
import math
import sqlite3

from . import paths
from .db import transaction

CITIES_DIR = paths.SEED / "cities"


def _hm(t: str) -> int:
    h, m = t.split(":")
    return int(h) * 3600 + int(m) * 60


def _dist(a, b) -> float:
    kx = 111_320.0 * math.cos(math.radians((a[0] + b[0]) / 2))
    return math.hypot((b[1] - a[1]) * kx, (b[0] - a[0]) * 110_540.0)


def build(conn: sqlite3.Connection) -> dict[str, int]:
    pos = {sid: (lat, lon) for sid, lat, lon in conn.execute("SELECT id, lat, lon FROM station WHERE lat IS NOT NULL")}
    course: dict[tuple, list] = {}
    for line, a, b, lat, lon in conn.execute("SELECT line_id, station_a, station_b, lat, lon FROM geo_track ORDER BY line_id, station_a, station_b, seq"):
        course.setdefault((line, a, b), []).append((lat, lon))
    routes: dict[str, list[int]] = {}
    line_of = dict(conn.execute("SELECT id, line_id FROM route"))
    for rid, sid in conn.execute("SELECT route_id, station_id FROM route_stop ORDER BY route_id, seq"):
        routes.setdefault(rid, []).append(sid)

    def hop_m(line, a, b) -> float:
        pts = course.get((line, min(a, b), max(a, b)))
        if pts and len(pts) >= 2:
            return sum(_dist(p, q) for p, q in zip(pts, pts[1:]))
        return _dist(pos[a], pos[b]) * 1.2 if a in pos and b in pos else 1500.0

    next_id = (conn.execute("SELECT MAX(id) FROM tt_pattern").fetchone()[0] or 0) + 1
    patterns, stops, trips = [], [], []
    for path in sorted(CITIES_DIR.glob("*/service.csv")):
        slug = path.parent.name
        for row in csv.DictReader(path.open(encoding="utf-8")):
            line = row["line_id"]
            for rid in sorted(r for r, l in line_of.items() if l == line):
                ids = routes.get(rid, [])
                if len(ids) < 2:
                    continue
                hops = [hop_m(line, a, b) for a, b in zip(ids, ids[1:])]
                if row["end_to_end_min"]:
                    speed = sum(hops) / (float(row["end_to_end_min"]) * 60)
                else:
                    speed = float(row["speed_kmh"]) / 3.6
                offsets, t = [0], 0.0
                for h in hops:
                    t += h / speed
                    offsets.append(round(t))
                pid = next_id
                next_id += 1
                patterns.append((pid, rid, row["day_type"], f"estimate:{slug}", "service.csv"))
                stops.extend((pid, i, s, o) for i, (s, o) in enumerate(zip(ids, offsets)))
                first, last, every = _hm(row["first"]), _hm(row["last"]), int(row["headway_min"]) * 60
                trips.extend((pid, n + 1, start) for n, start in enumerate(range(first, last + 1, every)))
    with transaction(conn):
        conn.execute("DELETE FROM tt_pattern WHERE source LIKE 'estimate:%'")
        conn.executemany("INSERT INTO tt_pattern (id, route_id, day_type, source, sheet) VALUES (?, ?, ?, ?, ?)", patterns)
        conn.executemany("INSERT INTO tt_pattern_stop (pattern_id, seq, station_id, offset_s) VALUES (?, ?, ?, ?)", stops)
        conn.executemany("INSERT INTO tt_trip (pattern_id, trip_no, start_s) VALUES (?, ?, ?)", trips)
    return {"patterns": len(patterns), "trips": len(trips)}
