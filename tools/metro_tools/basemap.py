"""The map under the metro: Tehran's roads and place names from OpenStreetMap, packed into one
small file the app draws itself (no internet, no tile server), and the metro tracks' real course.

  fetch-basemap   OSM -> data/osm/raw/basemap/*.json (tile by tile, resumable)  ->  assets/map/tehran.bin
  fetch-tracks    OSM route relations -> data/seed/geo_tracks.csv (the course of each hop between stations)

Coordinates are metres on the same plane the app uses (origin LAT0/LON0, x east, y south).
"""

import csv
import heapq
import json
import math
import re
import struct
import time
import zlib
from pathlib import Path

from . import osm, paths
from .brt import _query as overpass
from .cities import TEHRAN, City
from .place_english import english_for, load_table

# Tehran's (the metro tracks below are Tehran's); every other city's map comes from its own [City] (cities.py).
BBOX = TEHRAN.bbox                        # south, west, north, east
LAT0, LON0 = TEHRAN.lat0, TEHRAN.lon0     # the plane's origin (the app uses the same)
RAW_DIR = TEHRAN.raw_dir
GEO_TRACKS_CSV = paths.SEED / "geo_tracks.csv"

# Layers drawn from the zoomed-out view inward; each lists the OSM highway values it holds.
LAYERS = [
    ("major", ("motorway", "trunk", "primary", "motorway_link", "trunk_link", "primary_link"), 2.5),
    ("secondary", ("secondary", "secondary_link"), 2.5),
    ("tertiary", ("tertiary", "tertiary_link"), 2.5),
    ("minor", ("residential", "unclassified", "living_street"), 3.0),
]
PLACES = ("city", "town", "suburb", "neighbourhood", "quarter")
_LATIN = re.compile(r"[A-Za-z]")
_PERSIAN = re.compile(r"[\u0600-\u06FF]")

KX = 110_540.0 * math.cos(math.radians(LAT0))


def xy(lat: float, lon: float, city: City = TEHRAN) -> tuple[float, float]:
    """Metres east / south of [city]'s origin (the app's plane for that city: model/MapPlane.kt)."""
    kx = KX if city is TEHRAN else 110_540.0 * math.cos(math.radians(city.lat0))
    return (lon - city.lon0) * kx, -(lat - city.lat0) * 110_540.0


def english_label(tags: dict) -> str:
    """Latin place name from OSM, or empty so the app keeps the Persian label.

    Does not invent a transliteration: only `name:en`, or `name` when that name is already Latin.
    """
    for key in ("name:en", "name"):
        value = (tags.get(key) or "").strip()
        if value and _LATIN.search(value) and not _PERSIAN.search(value):
            return value
    return ""


def _read_varint(data: bytes, i: int) -> tuple[int, int]:
    shift = 0
    result = 0
    while True:
        b = data[i]
        i += 1
        result |= (b & 0x7F) << shift
        if b & 0x80 == 0:
            break
        shift += 7
    return (result >> 1) ^ -(result & 1), i


def unpack_places(path: Path) -> list[tuple[int, int, int, str, str]]:
    """Places packed in an MBM1 file: kind, x, y, Persian name, English name (empty if no trailer)."""
    raw = zlib.decompress(path.read_bytes())
    if raw[:4] != b"MBM1":
        raise ValueError(f"{path.name} is not an MBM1 map")
    i = 5
    for _ in range(raw[4]):
        count = struct.unpack_from("<I", raw, i)[0]
        i += 4
        for _n in range(count):
            n, i = _read_varint(raw, i)
            for _k in range(n):
                _, i = _read_varint(raw, i)
                _, i = _read_varint(raw, i)
    count = struct.unpack_from("<I", raw, i)[0]
    i += 4
    places = []
    for _ in range(count):
        kind = raw[i]
        i += 1
        x, y = struct.unpack_from("<ii", raw, i)
        i += 8
        n = raw[i]
        i += 1
        name = raw[i:i + n].decode("utf-8")
        i += n
        places.append([kind, x, y, name, ""])
    if i + 4 <= len(raw):
        en_count = struct.unpack_from("<I", raw, i)[0]
        i += 4
        if en_count == count:
            for k in range(count):
                n = raw[i]
                i += 1
                places[k][4] = raw[i:i + n].decode("utf-8")
                i += n
    return [tuple(p) for p in places]


def _pack_name(name: str) -> bytes:
    raw = name.encode("utf-8")
    if len(raw) > 255:
        raise ValueError(f"map label longer than 255 bytes: {name[:40]}")
    return struct.pack("<B", len(raw)) + raw


def with_english(path: Path, english: list[str], out: Path | None = None) -> dict:
    """Keeps the packed roads and Persian labels; appends one English label per place."""
    raw = zlib.decompress(path.read_bytes())
    places = unpack_places(path)
    if len(english) != len(places):
        raise ValueError(f"{path.name}: {len(english)} English labels for {len(places)} places")
    # Drop a previous English trailer so the command can be run twice.
    i = 5
    for _ in range(raw[4]):
        count = struct.unpack_from("<I", raw, i)[0]
        i += 4
        for _n in range(count):
            n, i = _read_varint(raw, i)
            for _k in range(n):
                _, i = _read_varint(raw, i)
                _, i = _read_varint(raw, i)
    place_count = struct.unpack_from("<I", raw, i)[0]
    i += 4
    for _ in range(place_count):
        i += 1 + 8
        n = raw[i]
        i += 1 + n
    body = bytearray(raw[:i])
    body += struct.pack("<I", len(english))
    filled = 0
    for name in english:
        body += _pack_name(name)
        if name:
            filled += 1
    dest = out or path
    dest.write_bytes(zlib.compress(bytes(body), 9))
    return {"places": len(places), "english": filled, "bytes": dest.stat().st_size}


# --------------------------------------------------------------------------- fetch

def tiles(rows: int, cols: int, city: City = TEHRAN):
    s, w, n, e = city.bbox
    for r in range(rows):
        for c in range(cols):
            yield (s + (n - s) * r / rows, w + (e - w) * c / cols, s + (n - s) * (r + 1) / rows, w + (e - w) * (c + 1) / cols)


def fetch(layer: str, values: tuple[str, ...], rows: int, cols: int, pause: float = 4.0, city: City = TEHRAN) -> None:
    """Roads of one layer, tile by tile. A tile already on disk is not asked again."""
    city.raw_dir.mkdir(parents=True, exist_ok=True)
    pattern = "|".join(values)
    for i, (s, w, n, e) in enumerate(tiles(rows, cols, city)):
        out = city.raw_dir / f"{layer}_{i:02d}.json"
        if out.exists():
            continue
        q = f'[out:json][timeout:180];way["highway"~"^({pattern})$"]({s:.5f},{w:.5f},{n:.5f},{e:.5f});out geom qt;'
        elements = overpass(q, attempts=4, timeout=240)
        out.write_text(json.dumps({"elements": elements}, ensure_ascii=False), encoding="utf-8")
        print(f"basemap {layer} tile {i + 1}/{rows * cols}: {len(elements)} ways")
        time.sleep(pause)


def fetch_places(city: City = TEHRAN, out: Path | None = None, refresh: bool = False) -> Path:
    dest = out or (city.raw_dir / "places.json")
    if dest.exists() and not refresh:
        return dest
    dest.parent.mkdir(parents=True, exist_ok=True)
    s, w, n, e = city.bbox
    q = f'[out:json][timeout:120];node["place"~"^({"|".join(PLACES)})$"]["name"]({s},{w},{n},{e});out;'
    dest.write_text(json.dumps({"elements": overpass(q, attempts=4, timeout=180)}, ensure_ascii=False), encoding="utf-8")
    return dest


def match_english(places: list[tuple[int, int, int, str, str]], elements: list[dict], city: City) -> list[str]:
    """English label for each packed place: reviewed table first, then OSM, then the packed label."""
    table = load_table()
    by_xy: dict[tuple[int, int, int], str] = {}
    by_name: dict[str, set[str]] = {}
    for el in elements:
        tags = el.get("tags") or {}
        name = (tags.get("name") or "").strip()
        kind = tags.get("place") or ""
        if not name or kind not in PLACES or "lat" not in el:
            continue
        x, y = xy(el["lat"], el["lon"], city)
        key = (PLACES.index(kind), round(x), round(y))
        en = english_label(tags)
        if en and not by_xy.get(key):
            by_xy[key] = en
        elif key not in by_xy:
            by_xy[key] = en
        cleaned = osm.clean_name_fa(name)
        if en:
            by_name.setdefault(cleaned, set()).add(en)
    unique = {name: next(iter(vals)) for name, vals in by_name.items() if len(vals) == 1}
    out = []
    for kind, x, y, name, existing in places:
        reviewed = english_for(city.slug, kind, x, y, name, table)
        out.append(reviewed or by_xy.get((kind, x, y)) or unique.get(name) or existing)
    return out


def apply_english(city: City, places_json: Path | None = None, asset: Path | None = None) -> dict:
    """Adds reviewed or OSM English labels to an already packed city map without rebuilding the roads."""
    path = asset or city.roads_path
    places = unpack_places(path)
    elements = []
    if places_json is not None and places_json.exists():
        elements = json.loads(places_json.read_text(encoding="utf-8"))["elements"]
    english = match_english(places, elements, city)
    return with_english(path, english)


# --------------------------------------------------------------------------- simplify and pack

def simplify(points: list[tuple[float, float]], tolerance: float) -> list[tuple[float, float]]:
    """Douglas-Peucker on a plane in metres (iterative: some ways have thousands of points)."""
    if len(points) < 3:
        return points
    keep = [False] * len(points)
    keep[0] = keep[-1] = True
    stack = [(0, len(points) - 1)]
    while stack:
        a, b = stack.pop()
        (ax, ay), (bx, by) = points[a], points[b]
        dx, dy = bx - ax, by - ay
        norm = math.hypot(dx, dy) or 1e-9
        far, far_d = -1, 0.0
        for i in range(a + 1, b):
            px, py = points[i]
            d = abs(dy * (px - ax) - dx * (py - ay)) / norm if norm > 1e-6 else math.hypot(px - ax, py - ay)
            if d > far_d:
                far, far_d = i, d
        if far_d > tolerance:
            keep[far] = True
            stack += [(a, far), (far, b)]
    return [p for p, k in zip(points, keep) if k]


def _varint(out: bytearray, value: int) -> None:
    value = (value << 1) ^ (value >> 63)          # zigzag
    while value > 0x7F:
        out.append((value & 0x7F) | 0x80)
        value >>= 7
    out.append(value)


def _polylines(layer: str, tolerance: float, city: City = TEHRAN, raw_dir: Path | None = None) -> list[list[tuple[float, float]]]:
    out = []
    for f in sorted((raw_dir or city.raw_dir).glob(f"{layer}_*.json")):
        for el in json.loads(f.read_text(encoding="utf-8"))["elements"]:
            geom = el.get("geometry")
            if el.get("type") != "way" or not geom or len(geom) < 2:
                continue
            pts = simplify([xy(g["lat"], g["lon"], city) for g in geom], tolerance)
            if len(pts) >= 2:
                out.append(pts)
    return out


def build(city: City = TEHRAN, raw_dir: Path | None = None, out: Path | None = None) -> dict:
    """Packs the fetched tiles into the city's asset (assets/map/<slug>.bin): zlib( magic, layers, places ).

    Points are decimetres on the plane, each polyline a first point then zigzag-varint deltas.
    """
    body = bytearray()
    counts = {}
    seen: set[tuple] = set()
    layers = []
    for name, _values, tol in LAYERS:
        polys = _polylines(name, tol, city, raw_dir)
        # The tiles overlap along their edges: one way is asked twice. Drop exact repeats.
        unique = []
        for p in polys:
            key = (round(p[0][0]), round(p[0][1]), round(p[-1][0]), round(p[-1][1]), len(p))
            if key not in seen:
                seen.add(key)
                unique.append(p)
        layers.append((name, unique))
        counts[name] = len(unique)
    body += struct.pack("<4sB", b"MBM1", len(layers))
    for _, polys in layers:
        body += struct.pack("<I", len(polys))
        for p in polys:
            _varint(body, len(p))
            px = py = 0
            for x, y in p:
                ix, iy = round(x * 10), round(y * 10)
                _varint(body, ix - px)
                _varint(body, iy - py)
                px, py = ix, iy
    places = []
    pf = (raw_dir or city.raw_dir) / "places.json"
    if pf.exists():
        for el in json.loads(pf.read_text(encoding="utf-8"))["elements"]:
            tags = el.get("tags") or {}
            name = tags.get("name", "").strip()
            kind = tags.get("place", "")
            if name and kind in PLACES:
                x, y = xy(el["lat"], el["lon"], city)
                fa = osm.clean_name_fa(name)
                en = english_for(city.slug, PLACES.index(kind), round(x), round(y), fa) or english_label(tags)
                places.append((PLACES.index(kind), round(x), round(y), fa, en))
    body += struct.pack("<I", len(places))
    for kind, x, y, name, _en in places:
        body += struct.pack("<Bii", kind, x, y) + _pack_name(name)
    body += struct.pack("<I", len(places))
    english_n = 0
    for _kind, _x, _y, _name, name_en in places:
        body += _pack_name(name_en)
        if name_en:
            english_n += 1
    asset = out or city.roads_path
    asset.parent.mkdir(parents=True, exist_ok=True)
    asset.write_bytes(zlib.compress(bytes(body), 9))
    counts["places"] = len(places)
    counts["english"] = english_n
    counts["bytes"] = asset.stat().st_size
    return counts


# --------------------------------------------------------------------------- metro tracks

def _key(lat: float, lon: float) -> tuple[int, int]:
    return round(lat * 1e6), round(lon * 1e6)


def fetch_tracks() -> dict:
    """The real course of every hop between two neighbouring stations, from the OSM route
    relations: the rails of a line form a graph, and each hop follows the shortest rail path
    between its two stations. Hops that find no path are left out (the app draws a straight line)."""
    routes = list(csv.DictReader(open(paths.SEED / "routes.csv", encoding="utf-8")))
    stops = list(csv.DictReader(open(paths.SEED / "route_stops.csv", encoding="utf-8")))
    stations = {int(r["id"]): (float(r["lat"]), float(r["lon"]))
                for r in csv.DictReader(open(paths.SEED / "stations.csv", encoding="utf-8")) if r["lat"]}
    ids = ",".join(r["osm_id"] for r in routes if r["osm_id"])
    cache = RAW_DIR / "metro_relations.json"
    RAW_DIR.mkdir(parents=True, exist_ok=True)
    if cache.exists():
        elements = json.loads(cache.read_text(encoding="utf-8"))["elements"]
    else:
        elements = overpass(f"[out:json][timeout:180];rel(id:{ids});out geom;", attempts=4, timeout=240)
        cache.write_text(json.dumps({"elements": elements}, ensure_ascii=False), encoding="utf-8")

    # One graph per line (all its directions together).
    line_of = {r["osm_id"]: r["line_id"] for r in routes}
    graphs: dict[str, dict] = {}
    for rel in elements:
        line = line_of.get(str(rel["id"]))
        if not line:
            continue
        g = graphs.setdefault(line, {})
        for m in rel.get("members", []):
            geom = m.get("geometry")
            if m.get("type") != "way" or not geom or len(geom) < 2:
                continue
            for a, b in zip(geom, geom[1:]):
                ka, kb = _key(a["lat"], a["lon"]), _key(b["lat"], b["lon"])
                if ka == kb:
                    continue
                d = osm.distance_m(a["lat"], a["lon"], b["lat"], b["lon"])
                g.setdefault(ka, {})[kb] = d
                g.setdefault(kb, {})[ka] = d

    def nearest(graph, lat, lon):
        best = min(graph, key=lambda k: (k[0] / 1e6 - lat) ** 2 + ((k[1] / 1e6 - lon) * 0.82) ** 2)
        return best if osm.distance_m(lat, lon, best[0] / 1e6, best[1] / 1e6) <= 450 else None

    def shortest(graph, src, dst):
        dist, prev, heap = {src: 0.0}, {}, [(0.0, src)]
        while heap:
            d, u = heapq.heappop(heap)
            if u == dst:
                break
            if d > dist.get(u, 1e18):
                continue
            for v, w in graph.get(u, {}).items():
                nd = d + w
                if nd < dist.get(v, 1e18):
                    dist[v], prev[v] = nd, u
                    heapq.heappush(heap, (nd, v))
        if dst not in dist:
            return None
        path, u = [dst], dst
        while u != src:
            u = prev[u]
            path.append(u)
        return path[::-1]

    route_line = {r["id"]: r["line_id"] for r in routes}
    seqs: dict[str, list[int]] = {}
    for r in sorted(stops, key=lambda r: (r["route_id"], int(r["seq"]))):
        seqs.setdefault(r["route_id"], []).append(int(r["station_id"]))
    pairs = {}
    for route_id, ids_ in seqs.items():
        line = route_line.get(route_id)
        if line in graphs:
            for a, b in zip(ids_, ids_[1:]):
                if a != b and a in stations and b in stations:
                    pairs[(line, min(a, b), max(a, b))] = None
    rows, missing = [], []
    for (line, a, b) in sorted(pairs):
        graph = graphs[line]
        sa, sb = nearest(graph, *stations[a]), nearest(graph, *stations[b])
        path = shortest(graph, sa, sb) if sa and sb and sa != sb else None
        if not path:
            missing.append((line, a, b))
            continue
        pts = simplify([xy(k[0] / 1e6, k[1] / 1e6) for k in path], 2.0)
        keep = {xy(k[0] / 1e6, k[1] / 1e6): k for k in path}
        for seq, p in enumerate(pts):
            k = keep[p]
            rows.append({"line_id": line, "station_a": a, "station_b": b, "seq": seq,
                         "lat": f"{k[0] / 1e6:.6f}", "lon": f"{k[1] / 1e6:.6f}"})
    with GEO_TRACKS_CSV.open("w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["line_id", "station_a", "station_b", "seq", "lat", "lon"], lineterminator="\n")
        w.writeheader()
        w.writerows(rows)
    return {"hops": len(pairs), "with_course": len(pairs) - len(missing), "missing": len(missing), "points": len(rows)}
