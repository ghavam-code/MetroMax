"""The real course of every metro hop (Tehran and the other cities) the owner's file draws straight (only two points) or not at all, from the lines'
own OpenStreetMap route relations in a downloaded extract (work/iran-*.osm.pbf), plus a check of every course
against the rails.

  python -m metro_tools pbf-courses <file.osm.pbf> [--write]

- Source: each line's route relations (routes.csv osm_id), read from the extract: no free rail graph, so a hop cannot
  wander onto a depot track or another line's rails at an interchange. Each relation's track ways are chained
  (osm_course.chain) and cut between neighbouring stations (neshan_import.cut), like osm-course.
- Hops whose course is missing or has two points are filled, and a drawn course more than 50 m off the rails is
  replaced by the OSM course on the rails, coarse or not (owner, Nov 2026: OSM is the base); every other drawn course stays. The result goes
  to the overlay data/seed/geo_tracks_osm.csv (kept rows of other hops untouched), which load-seed lays over
  geo_tracks.csv, so import-neshan does not undo it.
- Check: every hop's course (new and old) is sampled every 25 m and measured against the nearest railway way of the
  extract; a hop with a sample more than 50 m from any rail, or a jump of more than 400 m between two points of its
  course, is listed in work/course_check.md. Nothing is guessed: a hop the relations do not reach stays as it was.
"""

import math
from collections import defaultdict
from pathlib import Path

import osmium

from . import paths
from .neshan_import import FIELDS, cut, read, simplify, write
from .osm_course import OVERLAY_CSV, chain

SEED = paths.SEED
REPORT = paths.REPO / "work" / "course_check.md"
# Every city's box (cities.py): Tehran with Karaj, Parand and the airport, and the other cities.
BOXES = [c.bbox for c in __import__("metro_tools.cities", fromlist=["ALL"]).ALL]
RAIL = {"subway", "light_rail", "rail", "construction", "narrow_gauge"}
MAX_OFF_STATION_M = 300.0
MAX_OFF_RAIL_M = 50.0
MAX_JUMP_M = 400.0
CELL = 0.005                                      # grid cell (deg) for the rail index


def _m(a, b) -> float:
    kx = 111_320.0 * math.cos(math.radians((a[0] + b[0]) / 2))
    return math.hypot((b[1] - a[1]) * kx, (b[0] - a[0]) * 110_540.0)


def _inside(lat, lon) -> bool:
    return any(s - 0.05 <= lat <= n + 0.05 and w - 0.05 <= lon <= e + 0.05 for s, w, n, e in BOXES)


def read_pbf(pbf: Path, relation_ids: set[int]):
    """The relations (Overpass-like dicts with member geometry) and every railway way in the box."""
    rels, wanted = {}, set()
    for r in osmium.FileProcessor(str(pbf), osmium.osm.RELATION).with_filter(osmium.filter.IdFilter(relation_ids)):
        rels[r.id] = {"type": "relation", "id": r.id, "tags": dict(r.tags),
                      "members": [{"type": "way" if m.type == "w" else m.type, "ref": m.ref, "role": m.role} for m in r.members]}
        wanted.update(m.ref for m in r.members if m.type == "w")
    geom, rails = {}, []
    proc = osmium.FileProcessor(str(pbf), osmium.osm.NODE | osmium.osm.WAY).with_locations().with_filter(osmium.filter.KeyFilter("railway"))
    for w in proc:
        if not w.is_way():
            continue
        pts = [(n.location.lat, n.location.lon) for n in w.nodes if n.location.valid()]
        if w.id in wanted:
            geom[w.id] = pts
        if w.tags.get("railway") in RAIL and len(pts) >= 2 and any(_inside(*p) for p in pts):
            metro = w.tags.get("railway") in ("subway", "light_rail") or w.tags.get("construction") in ("subway", "light_rail")
            rails.append((pts, metro, [n.ref for n in w.nodes if n.location.valid()]))
    for rel in rels.values():
        for m in rel["members"]:
            if m["type"] == "way" and m["ref"] in geom:
                m["geometry"] = [{"lat": la, "lon": lo} for la, lo in geom[m["ref"]]]
    return rels, rails


class RailIndex:
    """Nearest-rail distance by a coarse grid of segments."""

    def __init__(self, rails):
        self.grid = defaultdict(list)
        for pts, _metro, _refs in rails:
            for a, b in zip(pts, pts[1:]):
                for gx in range(int(min(a[1], b[1]) / CELL), int(max(a[1], b[1]) / CELL) + 1):
                    for gy in range(int(min(a[0], b[0]) / CELL), int(max(a[0], b[0]) / CELL) + 1):
                        self.grid[(gx, gy)].append((a, b))

    def distance(self, p) -> float:
        gx, gy = int(p[1] / CELL), int(p[0] / CELL)
        best = math.inf
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                for a, b in self.grid.get((gx + dx, gy + dy), ()):
                    best = min(best, _seg(p, a, b))
        return best


class TrackGraph:
    """The metro tracks (railway=subway / light_rail, also under construction) as a graph of shared nodes. A hop's path
    is searched only inside a corridor around the straight line between its stations and must stay close to that
    length, so it cannot detour over a depot or another line."""

    CORRIDOR_M = 350.0
    MAX_RATIO = 1.6
    SNAP_M = 250.0

    def __init__(self, ways):
        self.adj = defaultdict(dict)
        self.at = {}
        for pts, refs in ways:
            for (p, q), (u, v) in zip(zip(pts, pts[1:]), zip(refs, refs[1:])):
                d = _m(p, q)
                self.adj[u][v] = d
                self.adj[v][u] = d
                self.at[u], self.at[v] = p, q

    def path(self, a, b):
        import heapq
        straight = _m(a, b)
        near = [n for n, p in self.at.items() if _seg(p, a, b) <= self.CORRIDOR_M]
        if not near:
            return None
        allowed = set(near)
        src = min(near, key=lambda n: _m(self.at[n], a))
        dst = min(near, key=lambda n: _m(self.at[n], b))
        if _m(self.at[src], a) > self.SNAP_M or _m(self.at[dst], b) > self.SNAP_M or src == dst:
            return None
        dist, prev, heap = {src: 0.0}, {}, [(0.0, src)]
        while heap:
            d, u = heapq.heappop(heap)
            if u == dst:
                break
            if d > dist.get(u, math.inf):
                continue
            for v, w in self.adj[u].items():
                if v in allowed and d + w < dist.get(v, math.inf):
                    dist[v], prev[v] = d + w, u
                    heapq.heappush(heap, (d + w, v))
        if dst not in dist or dist[dst] > straight * self.MAX_RATIO + 200:
            return None
        out, u = [dst], dst
        while u != src:
            u = prev[u]
            out.append(u)
        pts = [a] + [self.at[n] for n in reversed(out)] + [b]
        return pts if len(pts) > 4 else None


def _seg(p, a, b) -> float:
    kx = 111_320.0 * math.cos(math.radians(p[0]))
    ax, ay = (a[1] - p[1]) * kx, (a[0] - p[0]) * 110_540.0
    bx, by = (b[1] - p[1]) * kx, (b[0] - p[0]) * 110_540.0
    dx, dy = bx - ax, by - ay
    L = dx * dx + dy * dy
    t = 0.0 if L == 0 else max(0.0, min(1.0, -(ax * dx + ay * dy) / L))
    return math.hypot(ax + t * dx, ay + t * dy)


def _samples(pts, step=25.0):
    out = [pts[0]]
    for a, b in zip(pts, pts[1:]):
        d = _m(a, b)
        n = int(d // step)
        for k in range(1, n + 1):
            t = k * step / d
            out.append((a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t))
        out.append(b)
    return out


def run(pbf: str, write_files: bool) -> dict:
    extra = [SEED / "karaj"] + sorted(p for p in (SEED / "cities").glob("*") if p.is_dir())
    stations = read(SEED / "stations.csv") + [r for d in extra for r in read(d / "stations.csv")]
    pos = {int(s["id"]): (float(s["lat"]), float(s["lon"])) for s in stations if s["lat"]}
    name = {int(s["id"]): s["name_fa"] for s in stations}
    routes = read(SEED / "routes.csv") + [r for d in extra for r in read(d / "routes.csv")]
    stops = read(SEED / "route_stops.csv") + [r for d in extra for r in read(d / "route_stops.csv")]
    line_of = {r["id"]: r["line_id"] for r in routes}
    seqs = defaultdict(list)
    for r in sorted(stops, key=lambda r: (r["route_id"], int(r["seq"]))):
        seqs[r["route_id"]].append(int(r["station_id"]))
    hops = sorted({(line_of[rid], min(a, b), max(a, b)) for rid, ids in seqs.items() if rid in line_of for a, b in zip(ids, ids[1:])})

    # The course each hop has now, as load-seed builds it: geo_tracks.csv with the overlay laid over it.
    current = defaultdict(list)
    for r in read(SEED / "geo_tracks.csv") + [r for d in extra if (d / "geo_tracks.csv").exists() for r in read(d / "geo_tracks.csv")]:
        current[(r["line_id"], int(r["station_a"]), int(r["station_b"]))].append((int(r["seq"]), float(r["lat"]), float(r["lon"])))
    overlay_rows = read(OVERLAY_CSV) if OVERLAY_CSV.exists() else []
    over = defaultdict(list)
    for r in overlay_rows:
        over[(r["line_id"], int(r["station_a"]), int(r["station_b"]))].append((int(r["seq"]), float(r["lat"]), float(r["lon"])))
    current.update(over)
    course_of = {k: [(la, lo) for _, la, lo in sorted(v)] for k, v in current.items()}

    rel_ids = {int(r["osm_id"]) for r in routes if r["osm_id"]}
    rels, rails = read_pbf(Path(pbf), rel_ids)
    index = RailIndex(rails)
    graph = TrackGraph([(pts, refs) for pts, metro, refs in rails if metro])
    courses = defaultdict(list)                   # line -> [(relation id, polyline)]
    for r in routes:
        if r["osm_id"] and int(r["osm_id"]) in rels:
            rel = rels[int(r["osm_id"])]
            if any(m.get("geometry") for m in rel["members"]):
                courses[r["line_id"]].append((rel["id"], chain(rel)))

    def rail_off(pts) -> float:
        return max(index.distance(p) for p in _samples(pts))

    new_rows, filled, left = [], [], []
    for key in hops:
        line, a, b = key
        now = course_of.get(key, [])
        straight = len(now) <= 2
        # A drawn course more than 50 m off the rails is replaced too (owner, Nov 2026: "only reality").
        off_now = rail_off(now) if not straight else None
        if not straight and off_now <= MAX_OFF_RAIL_M:
            continue
        if a not in pos or b not in pos:
            left.append((key, "no station position"))
            continue
        best = None
        for rid, poly in courses.get(line, []):
            pts, off = cut(poly, pos[a], pos[b])
            # A station dot may lie well beside its rails (Eram-e Sabz shares line 5's dot, 348 m off): an off-rail hop
            # looks further; course.fit later bends the course's ends onto the dots.
            if off <= (MAX_OFF_STATION_M if off_now is None else 500.0) and (best is None or off < best[1]):
                best = (pts, off, rid)
        pts = simplify(best[0]) if best else None
        jump = max((_m(p, q) for p, q in zip(pts, pts[1:])), default=0.0) if pts else math.inf
        # A drawn course off the rails takes OSM's relation course as it is, coarse or not (owner, Nov 2026: OSM is
        # the base); a straight hop wants detail, so a coarse relation course sends it to the tracks.
        if off_now is not None and pts is not None:
            pass
        elif pts is None or jump > MAX_JUMP_M or len(pts) <= 2:
            # The relation is too coarse here: the metro tracks themselves near the hop (graph.corridor).
            alt = graph.path(pos[a], pos[b])
            if alt is None:
                if off_now is not None:
                    left.append((key, f"drawn course {off_now:.0f} m off the rails; OSM has nothing more detailed"))
                elif rail_off([pos[a], pos[b]]) <= MAX_OFF_RAIL_M:
                    left.append((key, "straight in reality: the OSM rails run straight here too"))
                else:
                    why = "no OSM relation of the line reaches both stations" if best is None else f"OSM relation {best[2]} has no detail here"
                    left.append((key, why + "; no metro track found along the hop"))
                continue
            pts, best = simplify(alt), (alt, 0.0, "tracks")
        if off_now is not None:
            new_off = rail_off(pts)
            if new_off > off_now:
                left.append((key, f"drawn course {off_now:.0f} m off the rails; the OSM course is {new_off:.0f} m off"))
                continue
        course_of[key] = pts
        filled.append((key, best[2], len(pts)))
        for n, (la, lo) in enumerate(pts):
            new_rows.append({"line_id": line, "station_a": a, "station_b": b, "seq": n, "lat": f"{la:.6f}", "lon": f"{lo:.6f}"})

    # Check every hop that has a course against the rails.
    flagged = []
    for key in hops:
        pts = course_of.get(key)
        if not pts or len(pts) < 2:
            continue
        worst = max(index.distance(p) for p in _samples(pts))
        jump = max(_m(p, q) for p, q in zip(pts, pts[1:]))
        if worst > MAX_OFF_RAIL_M or jump > MAX_JUMP_M:
            flagged.append((key, worst, jump, len(pts)))

    def label(key):
        line, a, b = key
        return f"{line} {name.get(a, a)} - {name.get(b, b)}"

    lines = ["# Course check", "", f"Hops: {len(hops)}. Filled from OSM: {len(filled)}. Still straight or missing: {len(left)}. "
             f"Off the rails (> {MAX_OFF_RAIL_M:.0f} m) or with a jump (> {MAX_JUMP_M:.0f} m): {len(flagged)}.", "",
             "## Filled from OSM", ""] + [f"- {label(k)}: " + (f"relation {rid} (https://www.openstreetmap.org/relation/{rid})" if rid != "tracks" else "metro tracks along the hop") + f", {n} points" for k, rid, n in filled]
    lines += ["", "## Left as they are", ""] + [f"- {label(k)}: {why}" for k, why in left]
    lines += ["", "## Off the rails or jumping", ""] + [f"- {label(k)}: farthest {w:.0f} m from a rail, largest jump {j:.0f} m, {n} points" for k, w, j, n in flagged]
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    REPORT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    if write_files and new_rows:
        done = {(r["line_id"], r["station_a"], r["station_b"]) for r in new_rows}
        keep = [r for r in overlay_rows if (r["line_id"], int(r["station_a"]), int(r["station_b"])) not in done]
        write(OVERLAY_CSV, FIELDS["geo_tracks"], keep + new_rows)
    return {"hops": len(hops), "filled": len(filled), "left": len(left), "flagged": len(flagged), "rails": len(rails),
            "relations": len(rels), "report": str(REPORT)}
