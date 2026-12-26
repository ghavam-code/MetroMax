"""Places BRT stations on the schematic map, and takes positions from marks made on rides."""
from __future__ import annotations

import json
import math
import re
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path

from .. import osm, paths
from ..seed import read_csv, write_csv, LINE_FIELDS, STATION_FIELDS, ROUTE_FIELDS, ROUTE_STOP_FIELDS, \
    LINES_CSV, STATIONS_CSV, ROUTES_CSV, ROUTE_STOPS_CSV
from .common import FIRST_STATION_ID, SEED_DIR, _xy


# --------------------------------------------------------------------------- map layout

#: Metro stations whose schematic offset corrects a BRT station's position, and how far it reaches.
LAYOUT_NEIGHBOURS = 6
LAYOUT_SOFTEN_M = 300.0


def _solve3(m: list[list[float]], v: list[float]) -> list[float]:
    """Solves a 3x3 linear system (Cramer's rule; the normal equations are well conditioned)."""
    def det(a):
        return (a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1]) - a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0])
                + a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0]))
    d = det(m)
    out = []
    for col in range(3):
        mc = [[v[r] if c == col else m[r][c] for c in range(3)] for r in range(3)]
        out.append(det(mc) / d)
    return out


def layout(conn) -> int:
    """Places BRT stations on the metro's schematic map.

    The schematic is a distorted geography, so one global affine fit (lat/lon -> map) is
    corrected by the offsets of the nearest metro stations: a BRT stop above a metro
    station lands by its map position. Returns the number of stations placed.
    """
    metro = [(r["lat"], r["lon"], r["map_x"], r["map_y"]) for r in conn.execute(
        "SELECT lat, lon, map_x, map_y FROM station WHERE id < ? AND lat IS NOT NULL AND map_x IS NOT NULL",
        (FIRST_STATION_ID,))]
    brt = [(r["id"], r["lat"], r["lon"]) for r in conn.execute(
        "SELECT id, lat, lon FROM station WHERE id >= ? AND lat IS NOT NULL", (FIRST_STATION_ID,))]
    if len(metro) < 3 or not brt:
        return 0
    raw = [_xy(lat, lon) for lat, lon, _, _ in metro]
    # Centred: metres from the city's middle (raw x is ~4.6e6 m and ruins the solve's precision).
    cx = sum(p[0] for p in raw) / len(raw)
    cy = sum(p[1] for p in raw) / len(raw)
    pts = [(x - cx, y - cy) for x, y in raw]
    # Least squares for map = a*x + b*y + c, once per map axis.
    ata = [[0.0] * 3 for _ in range(3)]
    for x, y in pts:
        row = (x, y, 1.0)
        for i in range(3):
            for j in range(3):
                ata[i][j] += row[i] * row[j]
    coeffs = []
    for axis in (2, 3):
        atb = [sum(p[k] * m[axis] for p, m in zip(((x, y, 1.0) for x, y in pts), metro)) for k in range(3)]
        coeffs.append(_solve3(ata, atb))
    fit = lambda x, y: tuple(c[0] * x + c[1] * y + c[2] for c in coeffs)
    residual = [(m[2] - fit(*p)[0], m[3] - fit(*p)[1]) for p, m in zip(pts, metro)]

    placed = []
    for sid, lat, lon in brt:
        qx, qy = _xy(lat, lon)
        q = (qx - cx, qy - cy)
        near = sorted(range(len(pts)), key=lambda i: math.hypot(pts[i][0] - q[0], pts[i][1] - q[1]))[:LAYOUT_NEIGHBOURS]
        weights = [1 / (math.hypot(pts[i][0] - q[0], pts[i][1] - q[1]) + LAYOUT_SOFTEN_M) ** 2 for i in near]
        total = sum(weights)
        dx = sum(w * residual[i][0] for w, i in zip(weights, near)) / total
        dy = sum(w * residual[i][1] for w, i in zip(weights, near)) / total
        mx, my = fit(*q)
        placed.append((round(mx + dx, 3), round(my + dy, 3), sid))
    conn.executemany("UPDATE station SET map_x = ?, map_y = ? WHERE id = ?", placed)
    placed_ids = {p[2] for p in placed}
    filled = _fill_along_routes(conn, placed_ids)
    conn.commit()
    return len(placed) + filled


def _fill_along_routes(conn, located: set[int]) -> int:
    """Stations without a position (not in OSM yet): on the map between their placed line
    neighbours. Beyond a line's last placed station nothing is guessed: a street's course
    cannot be continued straight (Nov 2026: line 4 ran off the map that way); those stops
    appear once GPS-marked rides place them."""
    pos = {r[0]: (r[1], r[2]) for r in conn.execute(
        "SELECT id, map_x, map_y FROM station WHERE id >= ? AND map_x IS NOT NULL", (FIRST_STATION_ID,))}
    seqs = defaultdict(list)
    for route_id, sid in conn.execute(
            "SELECT rs.route_id, rs.station_id FROM route_stop rs JOIN route r ON r.id = rs.route_id "
            "WHERE r.line_id LIKE 'brt-%' ORDER BY rs.route_id, rs.seq"):
        seqs[route_id].append(sid)
    filled = {}
    for seq in seqs.values():
        known = [i for i, s in enumerate(seq) if s in pos or s in filled]
        if len(known) < 2:
            continue
        at = lambda i: pos.get(seq[i]) or filled[seq[i]]
        for a, b in zip(known, known[1:]):
            for k in range(a + 1, b):
                if seq[k] in pos or seq[k] in filled:
                    continue
                f = (k - a) / (b - a)
                (ax, ay), (bx, by) = at(a), at(b)
                filled[seq[k]] = (ax + (bx - ax) * f, ay + (by - ay) * f)
    conn.executemany("UPDATE station SET map_x = ?, map_y = ? WHERE id = ?",
                     [(round(x, 3), round(y, 3), sid) for sid, (x, y) in filled.items()])
    return len(filled)


# --------------------------------------------------------------------------- positions from rides

#: A marked BRT station takes its position from fixes this precise, this close in time to the mark.
MARK_FIX_ACCURACY_M = 20.0
MARK_FIX_WINDOW_MS = 10_000


def place_from_marks(conn, seed_dir: Path = SEED_DIR) -> int:
    """BRT stations the seed has no position for, placed where users marked them with a
    precise GPS fix (mean of those fixes). Written to the seed CSV, so the position stays
    through later `load-seed` runs; the map layout follows. Returns how many were placed."""
    if (seed_dir / "patterns.csv").exists():
        raise ValueError("Directional BRT seed: use the workbook importer")
    rows = conn.execute(
        """SELECT m.station_id, AVG(s.gps_lat), AVG(s.gps_lon), COUNT(*)
           FROM mark m JOIN station st ON st.id = m.station_id
           JOIN scan s ON s.session_id = m.session_id AND ABS(s.t - m.t) <= ?
           WHERE m.kind IN ('arrived', 'confirm_yes') AND st.id >= ? AND st.lat IS NULL
             AND s.gps_lat IS NOT NULL AND s.gps_acc <= ?
           GROUP BY m.station_id""",
        (MARK_FIX_WINDOW_MS, FIRST_STATION_ID, MARK_FIX_ACCURACY_M)).fetchall()
    if not rows:
        return 0
    placed = {sid: (lat, lon) for sid, lat, lon, _ in rows}
    conn.executemany("UPDATE station SET lat = ?, lon = ? WHERE id = ?", [(la, lo, sid) for sid, (la, lo) in placed.items()])
    stations = read_csv(seed_dir / STATIONS_CSV)
    for r in stations:
        if int(r["id"]) in placed and not r["lat"]:
            r["lat"], r["lon"] = (f"{v:.6f}" for v in placed[int(r["id"])])
    write_csv(seed_dir / STATIONS_CSV, STATION_FIELDS, stations)
    layout(conn)
    conn.commit()
    return len(placed)
