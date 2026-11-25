"""A line's course from one OpenStreetMap route relation, for lines the owner's file draws wrong (Nov 2026: the Parand
branch). Writes data/seed/geo_tracks_osm.csv, which load-seed lays over geo_tracks.csv hop by hop, so a later
`import-neshan --write` (which rewrites geo_tracks.csv) does not undo it.

  osm-course <line_id> <relation_id> [--fetch] [--write]

The relation is read from data/osm/raw/courses/<relation_id>.json (--fetch downloads it from Overpass first: only the
relation id is sent). Its track ways (members without a role) are chained into one polyline and cut between each two
neighbouring stations of the line's routes, the same way import-neshan cuts the owner's lines.
"""

import json
from pathlib import Path

from . import paths
from .neshan_import import FIELDS, cut, read, simplify, write

SEED = paths.SEED
OVERLAY_CSV = SEED / "geo_tracks_osm.csv"
RAW_DIR = paths.OSM_RAW / "courses"


def fetch(relation_id: int) -> Path:
    from .brt import _query as overpass
    RAW_DIR.mkdir(parents=True, exist_ok=True)
    out = RAW_DIR / f"{relation_id}.json"
    elements = overpass(f"[out:json][timeout:120];rel(id:{relation_id});out geom;", attempts=4, timeout=180)
    out.write_text(json.dumps({"elements": elements}, ensure_ascii=False), encoding="utf-8")
    return out


def chain(relation: dict) -> list[tuple[float, float]]:
    """The relation's track ways in member order, each turned to continue where the previous one ended."""
    ways = [[(p["lat"], p["lon"]) for p in m["geometry"]] for m in relation["members"]
            if m["type"] == "way" and not m.get("role") and m.get("geometry")]
    if not ways:
        raise SystemExit("the relation has no track ways")

    def gap(a, b):
        return (a[0] - b[0]) ** 2 + (a[1] - b[1]) ** 2

    line = list(ways[0])
    if len(ways) > 1 and min(gap(line[0], ways[1][0]), gap(line[0], ways[1][-1])) < min(gap(line[-1], ways[1][0]), gap(line[-1], ways[1][-1])):
        line.reverse()
    for w in ways[1:]:
        if gap(line[-1], w[-1]) < gap(line[-1], w[0]):
            w = w[::-1]
        line += w[1:] if gap(line[-1], w[0]) < 1e-12 else w
    return line


def run(line_id: str, relation_id: int, do_fetch: bool, write_files: bool) -> None:
    raw = fetch(relation_id) if do_fetch else RAW_DIR / f"{relation_id}.json"
    rel = next(e for e in json.loads(raw.read_text(encoding="utf-8"))["elements"] if e["type"] == "relation")
    tags = rel.get("tags", {})
    print(f"relation {relation_id}: {tags.get('name')} ({tags.get('from')} -> {tags.get('to')}), https://www.openstreetmap.org/relation/{relation_id}")
    course = chain(rel)
    pos = {int(s["id"]): (float(s["lat"]), float(s["lon"])) for s in read(SEED / "stations.csv") + read(SEED / "karaj" / "stations.csv") if s["lat"]}
    routes = {r["id"] for r in read(SEED / "routes.csv") if r["line_id"] == line_id}
    seqs: dict[str, list[int]] = {}
    for r in sorted((r for r in read(SEED / "route_stops.csv") if r["route_id"] in routes), key=lambda r: (r["route_id"], int(r["seq"]))):
        seqs.setdefault(r["route_id"], []).append(int(r["station_id"]))
    hops = sorted({(min(a, b), max(a, b)) for ids in seqs.values() for a, b in zip(ids, ids[1:])})
    rows, far = [], []
    for a, b in hops:
        if a not in pos or b not in pos:
            far.append(f"no position: {a}-{b}")
            continue
        pts, off = cut(course, pos[a], pos[b])
        if off > 300:
            far.append(f"station {off:.0f} m from the course: {a}-{b}")
            continue
        for n, (la, lo) in enumerate(simplify(pts)):
            rows.append({"line_id": line_id, "station_a": a, "station_b": b, "seq": n, "lat": f"{la:.6f}", "lon": f"{lo:.6f}"})
    print(f"{line_id}: {len(hops) - len(far)} of {len(hops)} hops from OSM, {len(course)} course points")
    for x in far:
        print("  " + x)
    if write_files:
        keep = [r for r in (read(OVERLAY_CSV) if OVERLAY_CSV.exists() else []) if r["line_id"] != line_id]
        write(OVERLAY_CSV, FIELDS["geo_tracks"], keep + rows)
        print(f"written {OVERLAY_CSV}")
