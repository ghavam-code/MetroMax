"""Schematic (diagram-style) layout of the network, like printed metro maps.

Geographic positions are cramped in the centre and every line wiggles. This
iterative layout starts from the geography (so the topology and orientation stay
familiar) but
  * makes hops roughly the same length, a bit longer in the crowded centre
    (room for station names),
  * snaps track directions to multiples of 45 degrees,
  * straightens lines (each station pulled toward the midpoint of its neighbours),
  * pushes stations away from each other and from unrelated tracks.
Result: data/seed/schematic.csv (station_id, map_x, map_y) in "hop" units, y down.
Pure standard library; render_preview() needs Pillow but is optional.
"""

import csv
import math
import sqlite3
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path

from . import paths
from .db import METRO_STATION

from .seed import SCHEMATIC_CSV


@dataclass(frozen=True)
class LayoutConfig:
    iterations: int = 1500
    # Phase 1 (untangle): even hop lengths and room in the centre; geography only seeds it.
    # Phase 2 (tidy): add the 45-degree snapping and stronger straightening.
    tidy_from: float = 0.5        # fraction of iterations after which phase 2 starts
    spring: float = 0.5           # pull hop length toward 1
    octilinear: float = 0.45      # rotate hops toward 0/45/90/... degrees (phase 2)
    straighten: float = 0.08      # station toward midpoint of its line neighbours (phase 1)
    straighten_tidy: float = 0.2  # ... in phase 2
    min_station_gap: float = 1.7  # non-neighbouring stations further apart than this (hops)
    min_track_gap: float = 1.0    # a station this far from tracks it is not on
    repel: float = 0.5
    # The centre has the most crossings: hops there aim for (1 + core_stretch) units,
    # fading to 1 with distance (Gaussian of radius core_radius hops) from the dense core.
    core_stretch: float = 0.4
    core_radius: float = 5.0


def load_network(conn: sqlite3.Connection):
    """Geographic points (metres, y down), unique edges, and per-route station sequences."""
    rows = conn.execute(f"SELECT id, lat, lon FROM station WHERE lat IS NOT NULL AND lon IS NOT NULL AND {METRO_STATION}").fetchall()
    lat0 = sum(r[1] for r in rows) / len(rows)
    lon0 = sum(r[2] for r in rows) / len(rows)
    kx = 110_540.0 * math.cos(math.radians(lat0))
    geo = {r[0]: ((r[2] - lon0) * kx, -(r[1] - lat0) * 110_540.0) for r in rows}

    routes: dict[str, list[int]] = defaultdict(list)
    for route_id, station_id in conn.execute("SELECT route_id, station_id FROM route_stop ORDER BY route_id, seq"):
        if station_id in geo:
            routes[route_id].append(station_id)
    edges = sorted({(min(a, b), max(a, b)) for seq in routes.values() for a, b in zip(seq, seq[1:])})
    triples = sorted({(a, b, c) if a < c else (c, b, a)
                      for seq in routes.values() for a, b, c in zip(seq, seq[1:], seq[2:])})
    return geo, edges, triples


def _seg_point(px, py, ax, ay, bx, by):
    """Closest point on segment ab to p, and the distance."""
    dx, dy = bx - ax, by - ay
    l2 = dx * dx + dy * dy
    t = 0.0 if l2 == 0 else max(0.0, min(1.0, ((px - ax) * dx + (py - ay) * dy) / l2))
    cx, cy = ax + t * dx, ay + t * dy
    return cx, cy, math.hypot(px - cx, py - cy)


def layout(geo: dict[int, tuple[float, float]], edges: list[tuple[int, int]],
           triples: list[tuple[int, int, int]], cfg: LayoutConfig = LayoutConfig()) -> dict[int, tuple[float, float]]:
    ids = sorted(geo)
    lengths = sorted(math.dist(geo[a], geo[b]) for a, b in edges)
    unit = lengths[len(lengths) // 2] or 1.0          # median hop -> 1
    pos = {i: [geo[i][0] / unit, geo[i][1] / unit] for i in ids}
    # Dense core = median position; per-hop target length is longer near it.
    core = (sorted(p[0] for p in pos.values())[len(ids) // 2], sorted(p[1] for p in pos.values())[len(ids) // 2])

    def stretch(x, y):
        return 1.0 + cfg.core_stretch * math.exp(-((x - core[0]) ** 2 + (y - core[1]) ** 2) / cfg.core_radius ** 2)

    target = {(a, b): stretch((pos[a][0] + pos[b][0]) / 2, (pos[a][1] + pos[b][1]) / 2) for a, b in edges}
    gap = {i: cfg.min_station_gap * stretch(*pos[i]) ** 0.5 for i in ids}
    neighbours = defaultdict(set)
    for a, b in edges:
        neighbours[a].add(b)
        neighbours[b].add(a)

    for it in range(cfg.iterations):
        heat = 1.0 - 0.8 * it / cfg.iterations          # big moves first, fine-tuning later
        tidy = it >= cfg.tidy_from * cfg.iterations
        octi = cfg.octilinear if tidy else 0.0
        straight = cfg.straighten_tidy if tidy else cfg.straighten
        move = {i: [0.0, 0.0] for i in ids}

        for a, b in edges:
            pa, pb = pos[a], pos[b]
            dx, dy = pb[0] - pa[0], pb[1] - pa[1]
            length = math.hypot(dx, dy) or 1e-6
            # spring toward unit length
            f = cfg.spring * (length - target[(a, b)]) / length / 2
            move[a][0] += f * dx; move[a][1] += f * dy
            move[b][0] -= f * dx; move[b][1] -= f * dy
            # rotate toward the nearest multiple of 45 degrees
            angle = math.atan2(dy, dx)
            snapped = round(angle / (math.pi / 4)) * (math.pi / 4)
            tx, ty = math.cos(snapped) * length, math.sin(snapped) * length
            cx, cy = (tx - dx) / 2 * octi, (ty - dy) / 2 * octi
            move[a][0] -= cx; move[a][1] -= cy
            move[b][0] += cx; move[b][1] += cy

        for a, b, c in triples:
            mx, my = (pos[a][0] + pos[c][0]) / 2, (pos[a][1] + pos[c][1]) / 2
            move[b][0] += (mx - pos[b][0]) * straight
            move[b][1] += (my - pos[b][1]) * straight

        if it % 3 == 0:
            for n, i in enumerate(ids):
                pi = pos[i]
                for j in ids[n + 1:]:
                    if j in neighbours[i]:
                        continue
                    pj = pos[j]
                    dx, dy = pi[0] - pj[0], pi[1] - pj[1]
                    d = math.hypot(dx, dy)
                    want = max(gap[i], gap[j])
                    if d < want:
                        d = d or 1e-3
                        f = cfg.repel * (want - d) / d / 2
                        move[i][0] += f * dx; move[i][1] += f * dy
                        move[j][0] -= f * dx; move[j][1] -= f * dy
                for a, b in edges:
                    if i == a or i == b:
                        continue
                    cx, cy, d = _seg_point(pi[0], pi[1], pos[a][0], pos[a][1], pos[b][0], pos[b][1])
                    if d < cfg.min_track_gap:
                        d = d or 1e-3
                        f = cfg.repel * (cfg.min_track_gap - d) / d
                        move[i][0] += f * (pi[0] - cx); move[i][1] += f * (pi[1] - cy)

        for i in ids:
            pos[i][0] += move[i][0] * heat
            pos[i][1] += move[i][1] * heat

    # Centre on the origin.
    cx = sum(p[0] for p in pos.values()) / len(pos)
    cy = sum(p[1] for p in pos.values()) / len(pos)
    return {i: (round(p[0] - cx, 3), round(p[1] - cy, 3)) for i, p in pos.items()}


def quality(pos, edges) -> dict[str, float]:
    """Share of hops within 5 degrees of an octilinear direction, and hop length spread."""
    ok, lens = 0, []
    for a, b in edges:
        dx, dy = pos[b][0] - pos[a][0], pos[b][1] - pos[a][1]
        angle = math.degrees(math.atan2(dy, dx)) % 45
        ok += min(angle, 45 - angle) <= 5
        lens.append(math.hypot(dx, dy))
    lens.sort()
    return {"octilinear_share": round(ok / len(edges), 3),
            "hop_min": round(lens[0], 2), "hop_median": round(lens[len(lens) // 2], 2), "hop_max": round(lens[-1], 2)}


def write_csv(pos: dict[int, tuple[float, float]], seed_dir: Path = paths.SEED) -> Path:
    path = seed_dir / SCHEMATIC_CSV
    with path.open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["station_id", "map_x", "map_y"])
        for i in sorted(pos):
            w.writerow([i, pos[i][0], pos[i][1]])
    return path


def render_preview(conn: sqlite3.Connection, pos: dict[int, tuple[float, float]], out: Path, px_per_hop: int = 60,
                   bends: list | None = None) -> None:
    """PNG for eyeballing the layout (English names; Pillow does not shape Persian)."""
    from PIL import Image, ImageDraw, ImageFont

    xs = [p[0] for p in pos.values()]
    ys = [p[1] for p in pos.values()]
    margin = 3
    w = int((max(xs) - min(xs) + 2 * margin) * px_per_hop)
    h = int((max(ys) - min(ys) + 2 * margin) * px_per_hop)
    img = Image.new("RGB", (w, h), "white")
    draw = ImageDraw.Draw(img)
    to_px = lambda p: ((p[0] - min(xs) + margin) * px_per_hop, (p[1] - min(ys) + margin) * px_per_hop)
    try:
        font = ImageFont.truetype("arial.ttf", max(10, px_per_hop // 5))
    except OSError:
        font = ImageFont.load_default()
    via = defaultdict(list)
    for line, a, b, _, x, y in bends or []:
        via[(line, a, b)].append((x, y))
    for route_id, line_id, color in conn.execute(
            "SELECT r.id, r.line_id, l.color FROM route r JOIN line l ON l.id = r.line_id"):
        seq = [s for (s,) in conn.execute("SELECT station_id FROM route_stop WHERE route_id = ? ORDER BY seq", (route_id,))]
        seq = [s for s in seq if s in pos]
        pts = [to_px(pos[seq[0]])] if seq else []
        for a, b in zip(seq, seq[1:]):
            mid = via.get((line_id, min(a, b), max(a, b)), [])
            pts += [to_px(p) for p in (mid if a < b else mid[::-1])] + [to_px(pos[b])]
        draw.line(pts, fill=color, width=max(3, px_per_hop // 8), joint="curve")
    names = dict(conn.execute("SELECT id, name_en FROM station"))
    r = max(3, px_per_hop // 10)
    for i, p in pos.items():
        x, y = to_px(p)
        draw.ellipse((x - r, y - r, x + r, y + r), fill="white", outline="black", width=2)
        draw.text((x + r + 2, y - r), names.get(i, str(i)), fill="black", font=font)
    img.save(out)
