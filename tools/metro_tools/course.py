"""Fits the drawn course of a hop to its two stations.

The course of the rails comes from OSM ways and the station from its own node, and the two rarely
meet: the way runs past the node (47 m at Borj-e Milad, 146 m at Beryanak, 348 m at Eram-e Sabz, whose
dot is shared with line 5) or runs on beyond it. Drawn as "station, course, station" that made a
little spur at the station, like a branch. `fit` keeps the shape of the course but makes it start
exactly at one station and end exactly at the other:

1. the course is cut to the part between the points nearest the two stations (no overshoot);
2. every point is shifted by a blend of the two stations' offsets from the course - all of A's offset
   at A, all of B's at B, sliding from one to the other along the way (a rubber sheet).

Pure functions on (lat, lon) pairs; used when the seed is loaded and by the website's map.
"""
from __future__ import annotations

import math

Point = tuple[float, float]


def _xy(p: Point, lat0: float) -> tuple[float, float]:
    return p[1] * math.cos(math.radians(lat0)) * 111_320.0, p[0] * 111_320.0


def _latlon(x: float, y: float, lat0: float) -> Point:
    return y / 111_320.0, x / (math.cos(math.radians(lat0)) * 111_320.0)


def _project(p, pts) -> tuple[float, tuple[float, float]]:
    """Arc length along `pts` of the point nearest `p`, and that point."""
    best = (float("inf"), 0.0, pts[0])
    run = 0.0
    for a, b in zip(pts, pts[1:]):
        length = math.hypot(b[0] - a[0], b[1] - a[1])
        t = 0.0 if length == 0 else max(0.0, min(1.0, ((p[0] - a[0]) * (b[0] - a[0]) + (p[1] - a[1]) * (b[1] - a[1])) / length ** 2))
        q = (a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1]))
        dist = math.hypot(p[0] - q[0], p[1] - q[1])
        if dist < best[0]:
            best = (dist, run + t * length, q)
        run += length
    return best[1], best[2]


def fit(a: Point, b: Point, course: list[Point]) -> list[Point]:
    """The points to draw between stations `a` and `b` (both left out): `course` cut and shifted so that
    "a, result, b" is one smooth line through both stations. Empty when the course is of no use (too
    short, or it does not run from a towards b): the hop is then drawn straight."""
    if len(course) < 2:
        return []
    lat0 = a[0]
    pts = [_xy(p, lat0) for p in course]
    pa, pb = _xy(a, lat0), _xy(b, lat0)
    sa, qa = _project(pa, pts)
    sb, qb = _project(pb, pts)
    if sb < sa:            # stored from b to a: turn it round
        pts.reverse()
        sa, qa = _project(pa, pts)
        sb, qb = _project(pb, pts)
    if sb - sa < 1.0:      # the course does not lead from a to b
        return []
    # the part of the course between the two nearest points, with its arc lengths
    inner, run = [], 0.0
    for p, q in zip(pts, pts[1:]):
        run += math.hypot(q[0] - p[0], q[1] - p[1])
        if sa < run < sb:
            inner.append((run, q))
    off_a = (pa[0] - qa[0], pa[1] - qa[1])
    off_b = (pb[0] - qb[0], pb[1] - qb[1])
    moved = []
    for s, p in inner:
        k = (s - sa) / (sb - sa)
        moved.append((p[0] + (1 - k) * off_a[0] + k * off_b[0], p[1] + (1 - k) * off_a[1] + k * off_b[1]))
    return [_latlon(x, y, lat0) for x, y in _without_spikes(pa, moved, pb)]


#: A turn sharper than this is no bend of the rails but a fault of the data (ways joined back to front).
SPIKE_DEG = 100.0


def _turn(p, q, r) -> float:
    v, w = (q[0] - p[0], q[1] - p[1]), (r[0] - q[0], r[1] - q[1])
    n, m = math.hypot(*v), math.hypot(*w)
    if n < 0.5 or m < 0.5:
        return 180.0          # a point on top of its neighbour adds nothing
    return math.degrees(math.acos(max(-1.0, min(1.0, (v[0] * w[0] + v[1] * w[1]) / n / m))))


def _without_spikes(a, pts: list, b) -> list:
    """`pts` without the points where the line a..pts..b doubles back on itself."""
    pts = list(pts)
    while pts:
        line = [a] + pts + [b]
        worst = max(range(1, len(line) - 1), key=lambda i: _turn(line[i - 1], line[i], line[i + 1]))
        if _turn(line[worst - 1], line[worst], line[worst + 1]) <= SPIKE_DEG:
            break
        del pts[worst - 1]
    return pts


def distance_m(p: Point, course: list[Point]) -> float:
    """How far (metres) the point lies from the course."""
    if len(course) < 2:
        return float("inf")
    pts = [_xy(q, p[0]) for q in course]
    xy = _xy(p, p[0])
    _, q = _project(xy, pts)
    return math.hypot(xy[0] - q[0], xy[1] - q[1])


def span_m(a: Point, b: Point, course: list[Point]) -> float:
    """Length (metres) of the part of the course between the points nearest `a` and `b`."""
    if len(course) < 2:
        return 0.0
    pts = [_xy(q, a[0]) for q in course]
    return abs(_project(_xy(b, a[0]), pts)[0] - _project(_xy(a, a[0]), pts)[0])
