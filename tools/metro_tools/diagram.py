"""Map layout traced by hand from the official diagram (data/seed/map_layout.json).

Each path in the JSON is a polyline of one line: points are stations or bare bends.
From it we derive
  * a position for every station on every route (stations missing from the JSON are
    spread evenly along the path between their nearest known neighbours), and
  * the bends of the track between two consecutive stations, so the app can draw the
    exact shape (e.g. line 7 turning between Modafean-e Salamat and Towhid).
Output: data/seed/schematic.csv and data/seed/schematic_bends.csv, in hops, y down.
"""

import csv
import json
import math
import sqlite3
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path

from . import paths
from .db import METRO_STATION
from .seed import SCHEMATIC_BENDS_CSV

LAYOUT_JSON = "map_layout.json"


@dataclass
class Polyline:
    line: str
    ids: list[int | None]                    # station id per point (None = bend)
    pts: list[tuple[float, float]]
    arcs: list[float] = field(default_factory=list)

    def __post_init__(self):
        self.arcs = [0.0]
        for a, b in zip(self.pts, self.pts[1:]):
            self.arcs.append(self.arcs[-1] + math.dist(a, b))

    def point_at(self, arc: float) -> tuple[float, float]:
        for i in range(len(self.pts) - 1):
            if self.arcs[i] <= arc <= self.arcs[i + 1]:
                span = self.arcs[i + 1] - self.arcs[i] or 1e-9
                t = (arc - self.arcs[i]) / span
                (x1, y1), (x2, y2) = self.pts[i], self.pts[i + 1]
                return x1 + (x2 - x1) * t, y1 + (y2 - y1) * t
        return self.pts[-1]

    def arc_of(self, station: int) -> float | None:
        return self.arcs[self.ids.index(station)] if station in self.ids else None


@dataclass
class DiagramResult:
    positions: dict[int, tuple[float, float]]
    bends: list[tuple[str, int, int, int, float, float]]   # line, a<b, seq, x, y (ordered a -> b)
    warnings: list[str]


def load_layout(seed_dir: Path = paths.SEED) -> dict | None:
    path = seed_dir / LAYOUT_JSON
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else None


def build(conn: sqlite3.Connection, layout: dict) -> DiagramResult:
    scale = float(layout.get("px_per_hop", 20))
    by_name = {name: sid for sid, name in conn.execute(f"SELECT id, name_fa FROM station WHERE {METRO_STATION}")}
    warnings: list[str] = []

    paths_: list[Polyline] = []
    for p in layout["paths"]:
        ids, pts = [], []
        for name, x, y in p["points"]:
            sid = None
            if name is not None:
                sid = by_name.get(name)
                if sid is None:
                    warnings.append(f"{p['line']}: unknown station {name!r} (treated as a bend)")
            ids.append(sid)
            pts.append((x / scale, y / scale))
        paths_.append(Polyline(p["line"], ids, pts))

    positions: dict[int, tuple[float, float]] = {}
    for path in paths_:
        for sid, pt in zip(path.ids, path.pts):
            if sid is None:
                continue
            if sid in positions and math.dist(positions[sid], pt) > 0.5:
                warnings.append(f"station {sid} drawn at two places: {positions[sid]} vs {pt}")
            positions.setdefault(sid, pt)

    # Arc position of each station along each path it lies on (incl. interpolated ones).
    arc_on: dict[tuple[int, int], float] = {}
    for pi, path in enumerate(paths_):
        for sid, arc in zip(path.ids, path.arcs):
            if sid is not None:
                arc_on[(pi, sid)] = arc

    routes = defaultdict(list)
    line_of = {}
    for route_id, line_id, sid in conn.execute(
            "SELECT s.route_id, r.line_id, s.station_id FROM route_stop s JOIN route r ON r.id = s.route_id "
            "ORDER BY s.route_id, s.seq"):
        routes[route_id].append(sid)
        line_of[route_id] = line_id

    def shared_path(line: str, a: int, b: int) -> int | None:
        for pi, path in enumerate(paths_):
            if path.line == line and (pi, a) in arc_on and (pi, b) in arc_on:
                return pi
        return None

    for route_id, seq in routes.items():
        line = line_of[route_id]
        known = [i for i, s in enumerate(seq) if s in positions]
        if not known:
            warnings.append(f"{route_id}: no station of this route is in {LAYOUT_JSON}")
            continue
        if known[0] != 0 or known[-1] != len(seq) - 1:
            warnings.append(f"{route_id}: route ends are missing from {LAYOUT_JSON}")
        for i, j in zip(known, known[1:]):
            if j - i < 2:
                continue
            a, b = seq[i], seq[j]
            pi = shared_path(line, a, b)
            for k in range(1, j - i):
                sid = seq[i + k]
                t = k / (j - i)
                if pi is not None:
                    arc = arc_on[(pi, a)] + (arc_on[(pi, b)] - arc_on[(pi, a)]) * t
                    pos = paths_[pi].point_at(arc)
                    arc_on.setdefault((pi, sid), arc)
                else:
                    (x1, y1), (x2, y2) = positions[a], positions[b]
                    pos = (x1 + (x2 - x1) * t, y1 + (y2 - y1) * t)
                positions.setdefault(sid, pos)

    bends: dict[tuple[str, int, int], list[tuple[float, float]]] = {}
    for route_id, seq in routes.items():
        line = line_of[route_id]
        for a, b in zip(seq, seq[1:]):
            key = (line, min(a, b), max(a, b))
            if key in bends:
                continue
            pi = shared_path(line, a, b)
            if pi is None:
                continue
            path = paths_[pi]
            lo, hi = sorted((arc_on[(pi, key[1])], arc_on[(pi, key[2])]))
            via = [pt for sid, pt, arc in zip(path.ids, path.pts, path.arcs)
                   if sid is None and lo < arc < hi]
            # Order from station_a (= key[1]) to station_b.
            if arc_on[(pi, key[1])] > arc_on[(pi, key[2])]:
                via.reverse()
            bends[key] = via

    rows = [(line, a, b, n, round(x, 3), round(y, 3))
            for (line, a, b), via in sorted(bends.items()) for n, (x, y) in enumerate(via)]
    return DiagramResult({k: (round(x, 3), round(y, 3)) for k, (x, y) in positions.items()}, rows, warnings)


def write_bends_csv(rows, seed_dir: Path = paths.SEED) -> Path:
    path = seed_dir / SCHEMATIC_BENDS_CSV
    with path.open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["line_id", "station_a", "station_b", "seq", "x", "y"])
        w.writerows(rows)
    return path
