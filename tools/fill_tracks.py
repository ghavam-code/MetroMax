"""Gives the hops `fetch-tracks` left straight (their line's OSM route relation has gaps) the real course of the rails:
all OSM railway ways around Tehran (subway, light rail, rail) form one graph and each missing hop follows the shortest
rail path between its two stations. A path longer than 1.3 x the straight distance (+300 m) is refused (a detour over
another line). Adds rows to data/seed/geo_tracks.csv; existing rows are kept.

    python tools/fill_tracks.py <overpass json: way["railway"~subway|light_rail|rail](bbox); out geom tags>
"""
import csv
import heapq
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from metro_tools import basemap, osm, paths  # noqa: E402

SEED = paths.SEED
KINDS = {"subway", "light_rail", "rail", "narrow_gauge"}
GAP_M = 50.0
RATIO = 1.3  # a path longer than RATIO x straight (+300 m) is a detour


def main(src: str) -> None:
    ways = [e for e in json.load(open(src, encoding="utf-8"))["elements"]
            if e["type"] == "way" and e.get("tags", {}).get("railway") in KINDS and len(e.get("geometry", [])) > 1]
    g: dict = {}
    for w in ways:
        geom = w["geometry"]
        for a, b in zip(geom, geom[1:]):
            ka, kb = basemap._key(a["lat"], a["lon"]), basemap._key(b["lat"], b["lon"])
            if ka == kb:
                continue
            d = osm.distance_m(a["lat"], a["lon"], b["lat"], b["lon"])
            g.setdefault(ka, {})[kb] = d
            g.setdefault(kb, {})[ka] = d
    # Small breaks in the mapped rails (a piece's end that stops short of the next one, at portals and platforms):
    # every way end is joined to the nearest rail point of another way within GAP_M.
    ends = [basemap._key(w["geometry"][i]["lat"], w["geometry"][i]["lon"]) for w in ways for i in (0, -1)]
    grid: dict = {}
    for k in g:
        grid.setdefault((k[0] // 500, k[1] // 500), []).append(k)
    for e in ends:
        best, bd = None, GAP_M
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                for k in grid.get((e[0] // 500 + dx, e[1] // 500 + dy), []):
                    if k == e or k in g.get(e, {}):
                        continue
                    d = osm.distance_m(e[0] / 1e6, e[1] / 1e6, k[0] / 1e6, k[1] / 1e6)
                    if 0 < d < bd:
                        best, bd = k, d
        if best:
            g[e][best] = bd
            g[best][e] = bd
    stations = {r["id"]: (float(r["lat"]), float(r["lon"])) for r in csv.DictReader(open(SEED / "stations.csv", encoding="utf-8")) if r["lat"]}
    names = {r["id"]: r["name_fa"] for r in csv.DictReader(open(SEED / "stations.csv", encoding="utf-8"))}
    routes = {r["id"]: r["line_id"] for r in csv.DictReader(open(SEED / "routes.csv", encoding="utf-8"))}
    rows = list(csv.DictReader(open(SEED / "geo_tracks.csv", encoding="utf-8")))
    have = {(r["line_id"], r["station_a"], r["station_b"]) for r in rows}
    seqs: dict = {}
    for r in sorted(csv.DictReader(open(SEED / "route_stops.csv", encoding="utf-8")), key=lambda r: (r["route_id"], int(r["seq"]))):
        seqs.setdefault(r["route_id"], []).append(r["station_id"])
    missing = set()
    for rid, ids in seqs.items():
        line = routes[rid]
        if not line.startswith("tehran-") and not line.startswith("karaj"):
            continue
        for a, b in zip(ids, ids[1:]):
            lo, hi = sorted((int(a), int(b)))
            k = (line, str(lo), str(hi))
            if k not in have and str(lo) in stations and str(hi) in stations:
                missing.add(k)

    def nearest(lat, lon):
        best = min(g, key=lambda k: (k[0] / 1e6 - lat) ** 2 + ((k[1] / 1e6 - lon) * 0.82) ** 2)
        return best if osm.distance_m(lat, lon, best[0] / 1e6, best[1] / 1e6) <= 450 else None

    def shortest(src, dst):
        dist, prev, heap = {src: 0.0}, {}, [(0.0, src)]
        while heap:
            d, u = heapq.heappop(heap)
            if u == dst:
                break
            if d > dist.get(u, 1e18):
                continue
            for v, w in g.get(u, {}).items():
                if d + w < dist.get(v, 1e18):
                    dist[v], prev[v] = d + w, u
                    heapq.heappush(heap, (d + w, v))
        if dst not in dist:
            return None, None
        path, u = [dst], dst
        while u != src:
            u = prev[u]
            path.append(u)
        return path[::-1], dist[dst]

    added, refused = [], []
    for line, a, b in sorted(missing):
        (la, lo_), (lb, lob) = stations[a], stations[b]
        sa, sb = nearest(la, lo_), nearest(lb, lob)
        path, length = shortest(sa, sb) if sa and sb and sa != sb else (None, None)
        straight = osm.distance_m(la, lo_, lb, lob)
        label = f"{line} {names[a]} — {names[b]}"
        if not path or length > RATIO * straight + 300:
            refused.append(f"{label}: {'no rail path' if not path else f'{length:.0f} m vs {straight:.0f} m straight'}")
            continue
        pts = basemap.simplify([basemap.xy(k[0] / 1e6, k[1] / 1e6) for k in path], 2.0)
        keep = {basemap.xy(k[0] / 1e6, k[1] / 1e6): k for k in path}
        for seq, p in enumerate(pts):
            k = keep[p]
            rows.append({"line_id": line, "station_a": a, "station_b": b, "seq": seq, "lat": f"{k[0] / 1e6:.6f}", "lon": f"{k[1] / 1e6:.6f}"})
        added.append(f"{label}: {length:.0f} m (straight {straight:.0f} m)")
    with open(SEED / "geo_tracks.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["line_id", "station_a", "station_b", "seq", "lat", "lon"], lineterminator="\n")
        w.writeheader()
        w.writerows(rows)
    print(f"added {len(added)}:"), [print("  " + x) for x in added]
    print(f"still straight {len(refused)}:"), [print("  " + x) for x in refused]


if __name__ == "__main__":
    main(sys.argv[1])
