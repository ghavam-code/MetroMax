"""Official timetable -> compact tables for the app (tt_pattern, tt_pattern_stop, tt_trip).

5000+ scheduled trains share only ~60 distinct "patterns" (station list + time offsets
from the first station). A trip is then just (pattern, trip number, start time).
Each pattern is mapped to one of our routes (direction) so the app can follow it on the
network and the map.
"""

import sqlite3
from collections import defaultdict

from . import official
from .db import METRO_STATION
from .db import transaction

# Day types used by the app. Iranian week: Saturday-Wednesday = weekday.
DAY_TYPES = {"weekday", "thursday", "friday", "any"}


def _route_for(conn_routes: dict[str, list[int]], line: str, stations: list[int], line_of: dict[str, str]) -> str | None:
    """Our route of `line` that contains the pattern's stations in this order."""
    best = None
    for route_id, seq in conn_routes.items():
        # The route's own line, not its id: the Parand branch (tehran-1p) keeps ids that start with "tehran-1:".
        # A branch counts as its main line too (the Mehrabad sheets are filed under line 4, routes under tehran-4m).
        if not line_of.get(route_id, "").startswith(line):
            continue
        idx = [seq.index(s) if s in seq else -1 for s in stations]
        if min(idx) >= 0 and idx == sorted(idx):
            # Prefer the route that covers the pattern most tightly (branch vs main line).
            if best is None or len(seq) < len(conn_routes[best]):
                best = route_id
    return best


def build(conn: sqlite3.Connection, rows: list[dict] | None = None) -> dict[str, int]:
    rows = rows if rows is not None else official.load_timetable()
    ours = {official.norm(n): sid for sid, n in conn.execute(f"SELECT id, name_fa FROM station WHERE {METRO_STATION}")}
    routes: dict[str, list[int]] = defaultdict(list)
    for route_id, sid in conn.execute("SELECT route_id, station_id FROM route_stop ORDER BY route_id, seq"):
        routes[route_id].append(sid)

    line_of = dict(conn.execute("SELECT id, line_id FROM route"))

    def sec(t: str) -> int:
        return int(t[:2]) * 3600 + int(t[3:5]) * 60 + int(t[6:])

    trips: dict[tuple, list] = defaultdict(list)
    for r in rows:
        trips[(r["source"], r["sheet"], r["day_type"], r["trip"], r.get("express") == "1")].append(
            (int(r["seq"]), official.match_station(r["station"], ours), sec(r["time"])))

    patterns: dict[tuple, int] = {}
    pattern_rows, stop_rows, trip_rows, problems = [], [], [], []
    for (source, sheet, day_type, trip, express), stops in trips.items():
        stops.sort()
        if any(s is None for _, s, _ in stops):
            problems.append(f"{source}/{sheet}: unmatched station")
            continue
        line = official.SOURCE_LINE.get(source) or ("tehran-1p" if source == "parand" else None)
        if line is None:
            continue
        day = day_type if day_type in DAY_TYPES - {"any"} else "any"
        t0 = stops[0][2]
        offsets = tuple((s, t - t0) for _, s, t in stops)
        key = (source, sheet, day, offsets, express)
        if key not in patterns:
            route = _route_for(routes, line, [s for s, _ in offsets], line_of)
            if route is None:
                problems.append(f"{source}/{sheet}: no route of {line} matches")
                continue
            pid = len(patterns) + 1
            patterns[key] = pid
            pattern_rows.append((pid, route, day, int(express), source, sheet))
            stop_rows.extend((pid, i, s, o) for i, (s, o) in enumerate(offsets))
        trip_rows.append((patterns[key], int(trip), t0))

    # Trip numbers repeat between the sheets of one file; keep them unique per pattern.
    seen = set()
    unique_trips = []
    for row in sorted(trip_rows, key=lambda r: (r[0], r[2])):
        if (row[0], row[1]) in seen:
            continue
        seen.add((row[0], row[1]))
        unique_trips.append(row)

    with transaction(conn):
        conn.execute("DELETE FROM tt_trip")
        conn.execute("DELETE FROM tt_pattern_stop")
        conn.execute("DELETE FROM tt_pattern")
        conn.executemany("INSERT INTO tt_pattern (id, route_id, day_type, express, source, sheet) VALUES (?, ?, ?, ?, ?, ?)",
                         pattern_rows)
        conn.executemany("INSERT INTO tt_pattern_stop (pattern_id, seq, station_id, offset_s) VALUES (?, ?, ?, ?)",
                         stop_rows)
        conn.executemany("INSERT INTO tt_trip (pattern_id, trip_no, start_s) VALUES (?, ?, ?)", unique_trips)
    for p in sorted(set(problems)):
        print(f"timetable warning: {p}")
    return {"patterns": len(pattern_rows), "pattern_stops": len(stop_rows), "trips": len(unique_trips)}
