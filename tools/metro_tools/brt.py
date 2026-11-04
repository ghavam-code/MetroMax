"""Tehran BRT (bus rapid transit) from OpenStreetMap -> data/seed/brt/*.csv.

OSM knows only part of the network (Nov 2026: route relations for a few lines and
about 90 stop nodes named "... - سامانه N تندرو"). The order and the full set of stations
come from data/seed/brt/guide_order.csv (hand-editable, from a public guide); OSM gives
the positions it has, matched by name. Stations it lacks are kept without a position and
get one from GPS-marked rides. Kept apart from the metro seed so
that re-fetching either never touches the other; station ids start at FIRST_STATION_ID.
"""

import json
import math
import re
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path

from . import osm, paths
from .seed import read_csv, write_csv, LINE_FIELDS, STATION_FIELDS, ROUTE_FIELDS, ROUTE_STOP_FIELDS, \
    LINES_CSV, STATIONS_CSV, ROUTES_CSV, ROUTE_STOPS_CSV

SEED_DIR = paths.SEED / "brt"
GUIDE_CSV = "guide_order.csv"
RAW_FILE = paths.OSM_RAW / "brt.json"
NETWORK = "تندروی تهران"
FIRST_STATION_ID = 5001
BBOX = (35.55, 51.10, 35.85, 51.65)

# Trunk lines are numbered 101..110 in OSM (line 1 = 101); others (e.g. 161) are feeders.
TRUNK_REFS = range(101, 111)

# Passenger-facing line colours of the BRT map (OSM has none); a stable fallback per number.
COLORS = {
    1: "#D32F2F", 2: "#7B1FA2", 3: "#EC407A", 4: "#4FC3F7", 5: "#43A047",
    6: "#F9A825", 7: "#78909C", 8: "#FB8C00", 9: "#6D4C41", 10: "#00897B",
}

_SAMANEH = re.compile(r"\s*[-–،,]?\s*سامانه\s*([0-9۰-۹]+)\s*تندرو\s*$")
_DIRECTION = re.compile(r"\s*[،,]?\s*(شمال|جنوب|شرق|غرب)\s*به\s*(شمال|جنوب|شرق|غرب)\s*$")
_PREFIX = re.compile(r"^\s*(ایستگاه|ايستگاه)\s*(اتوبوس)?\s*(تندرو|بی\s*آر\s*تی|BRT)?\s*", re.IGNORECASE)
_DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹", "0123456789")
_TO_PERSIAN = str.maketrans("0123456789", "۰۱۲۳۴۵۶۷۸۹")

#: Two stop nodes of one line closer than this are one station (platforms of both directions).
MERGE_M = 250


#: BRT route relations seen in OSM (Nov 2026); fetched by id too, as a server under load
#: sometimes answers the tag search with nothing.
KNOWN_RELATIONS = (6696408, 9627636, 12107038, 12254606, 12447364, 17553175)


def build_queries(bbox=BBOX) -> list[str]:
    """Two light queries (one combined query timed out on the public servers, Nov 2026).
    Plain patterns only: Overpass rejects a character range of Persian digits (400)."""
    s, w, n, e = bbox
    ids = ",".join(str(i) for i in KNOWN_RELATIONS)
    routes = f"""[out:json][timeout:180];
rel["route"~"^(bus|trolleybus)$"]({s},{w},{n},{e})->.bus;
(rel.bus["network"~"BRT",i]; rel.bus["name"~"BRT|تندرو",i]; rel(id:{ids}););
out body;
node(r);
out body;
"""
    named = f"""[out:json][timeout:180];
node["name"~"تندرو"]({s},{w},{n},{e});
out body;
"""
    return [routes, named]


def _query(query: str, attempts: int = 3, timeout: int = 200) -> list[dict]:
    """Elements of one Overpass query. An empty answer with a server remark (out of time or
    memory under load) is a failure, not "no data": it is retried on the next server."""
    import time, urllib.error, urllib.parse, urllib.request
    body = urllib.parse.urlencode({"data": query}).encode()
    last = None
    for attempt in range(attempts):
        for endpoint in osm.ENDPOINTS:
            req = urllib.request.Request(endpoint, data=body, headers={"User-Agent": osm.USER_AGENT})
            try:
                with urllib.request.urlopen(req, timeout=timeout) as resp:
                    data = json.loads(resp.read())
                remark = data.get("remark", "")
                if not data.get("elements") and remark:
                    raise ValueError(f"server remark: {remark[:120]}")
                print(f"BRT OSM: {len(data.get('elements', []))} elements from {endpoint}")
                return data.get("elements", [])
            except (urllib.error.URLError, TimeoutError, ValueError, json.JSONDecodeError) as exc:
                print(f"BRT OSM: {endpoint} failed: {exc}")
                last = exc
        time.sleep(10 * (attempt + 1))
    raise RuntimeError(f"all Overpass endpoints failed: {last}")


def fetch(out_file: Path = RAW_FILE) -> Path:
    """Runs both queries and stores their elements together in one raw file."""
    elements, seen = [], set()
    for query in build_queries():
        for el in _query(query):
            if (el["type"], el["id"]) not in seen:
                seen.add((el["type"], el["id"]))
                elements.append(el)
    if not any(e["type"] == "relation" for e in elements):
        print("BRT OSM: warning - no route relation came back; lines are ordered by position only")
    out_file.parent.mkdir(parents=True, exist_ok=True)
    out_file.write_text(json.dumps({"elements": elements}, ensure_ascii=False), encoding="utf-8")
    return out_file


@dataclass
class Stop:
    name_fa: str
    lat: float | None
    lon: float | None
    osm_ids: set[int] = field(default_factory=set)

    @property
    def located(self) -> bool:
        return self.lat is not None and self.lon is not None


@dataclass
class BrtLine:
    number: int
    stops: list[Stop] = field(default_factory=list)   # in order along the line


def clean_name(name: str) -> tuple[str, int | None]:
    """'باغ فردوس، جنوب به شمال - سامانه ۷ تندرو' -> ('باغ فردوس', 7)."""
    number = None
    m = _SAMANEH.search(name)
    if m:
        number = int(m.group(1).translate(_DIGITS))
        name = name[:m.start()]
    name = _DIRECTION.sub("", name)
    name = _PREFIX.sub("", name).strip(" -–،,")
    return osm.clean_name_fa(name), number


def _xy(lat: float, lon: float) -> tuple[float, float]:
    """Metres on a local plane (enough for ordering and merging within the city)."""
    return lon * 111_320 * math.cos(math.radians(35.7)), lat * 110_540


def _merge(stops: list[Stop], into: list[Stop]) -> list[Stop]:
    """Adds [stops] to [into], merging same-name nodes within MERGE_M (both platforms)."""
    for s in stops:
        twin = next((t for t in into if osm.merge_key(t.name_fa) == osm.merge_key(s.name_fa)
                     and osm.distance_m(t.lat, t.lon, s.lat, s.lon) <= MERGE_M), None)
        if twin is None:
            into.append(Stop(s.name_fa, s.lat, s.lon, set(s.osm_ids)))
        else:
            n = len(twin.osm_ids)
            twin.lat = (twin.lat * n + s.lat) / (n + 1)
            twin.lon = (twin.lon * n + s.lon) / (n + 1)
            twin.osm_ids |= s.osm_ids
    return into


def _order_along_axis(stops: list[Stop]) -> list[Stop]:
    """Orders stops along their principal axis (BRT corridors are nearly straight streets)."""
    if len(stops) < 3:
        return stops
    pts = [_xy(s.lat, s.lon) for s in stops]
    mx = sum(p[0] for p in pts) / len(pts)
    my = sum(p[1] for p in pts) / len(pts)
    sxx = sum((p[0] - mx) ** 2 for p in pts)
    syy = sum((p[1] - my) ** 2 for p in pts)
    sxy = sum((p[0] - mx) * (p[1] - my) for p in pts)
    angle = 0.5 * math.atan2(2 * sxy, sxx - syy)
    ux, uy = math.cos(angle), math.sin(angle)
    return [s for _, s in sorted(zip([(p[0] - mx) * ux + (p[1] - my) * uy for p in pts], stops), key=lambda t: t[0])]


def _insert_by_position(ordered: list[Stop], extra: Stop) -> None:
    """Puts [extra] where it adds the least length to the chain of located stops."""
    at = [i for i, s in enumerate(ordered) if s.located]
    if len(at) < 2 or not extra.located:
        ordered.append(extra)
        return
    pts = [_xy(ordered[i].lat, ordered[i].lon) for i in at]
    e = _xy(extra.lat, extra.lon)
    d = lambda a, b: math.hypot(a[0] - b[0], a[1] - b[1])
    costs = [(d(pts[0], e), at[0]), (d(pts[-1], e), at[-1] + 1)]
    costs += [(d(pts[k], e) + d(e, pts[k + 1]) - d(pts[k], pts[k + 1]), at[k] + 1) for k in range(len(pts) - 1)]
    ordered.insert(min(costs)[1], extra)


_GENERIC = re.compile(r"\(.*?\)|میدان|پایانه|ترمینال|ایستگاه|تقاطع|مترو|شهید|دکتر|آیت\s*الله|اسلامی")


def name_key(name: str) -> str:
    """Spelling-insensitive key for matching a guide's station to an OSM stop:
    'میدان امام حسین (ع)' and 'امام حسین' match; 'انقلاب شمالی' and 'انقلاب جنوبی' do not."""
    return osm.merge_key(_GENERIC.sub("", osm.clean_name_fa(name)))


def _words(name: str) -> set[str]:
    return {w for w in re.split(r"[\s\-–،,]+", _GENERIC.sub(" ", osm.clean_name_fa(name))) if w and w != "و"}


def _fits(guide_name: str, osm_name: str) -> bool:
    """Every word of one name is in the other ("دانشگاه شریف" in "دانشگاه صنعتی شریف"), or
    most words are shared ("دانشگاه آزاد علوم تحقیقات" / "دانشگاه علوم و تحقیقات")."""
    a, b = _words(guide_name), _words(osm_name)
    if not a or not b:
        return False
    return a <= b or b <= a or len(a & b) / len(a | b) >= 0.6


_SIDE_WORD = re.compile(r"\s+(شرقی|غربی|شمالی|جنوبی)$")


def _collapse_sides(names: list[str]) -> list[str]:
    """A guide listing a station's two platforms one after the other ("نواب غربی", "نواب شرقی")
    names one station here: both directions of a line share the station list."""
    out: list[str] = []
    for n in names:
        base = _SIDE_WORD.sub("", n)
        if out and base != n and _SIDE_WORD.sub("", out[-1]) == base and out[-1] != base:
            out[-1] = base
        else:
            out.append(n)
    return out


#: Neighbouring entries closer than this with fitting names are one station (a terminal's
#: several platform records, or one guide name covering two of the city's names).
NEIGHBOUR_MERGE_M = 400


def _merge_neighbours(stops: list[Stop]) -> list[Stop]:
    """Merges consecutive stops that are one station: the same name (several platform
    records of a big square), or one name inside the other ("مشهدی رحیم زیبا" / "زیبا")."""
    out: list[Stop] = []
    for s in stops:
        prev = out[-1] if out else None
        if prev is not None:
            same = name_key(prev.name_fa) == name_key(s.name_fa)
            inside = _words(prev.name_fa) <= _words(s.name_fa) or _words(s.name_fa) <= _words(prev.name_fa)
            near = not (prev.located and s.located) or osm.distance_m(prev.lat, prev.lon, s.lat, s.lon) <= NEIGHBOUR_MERGE_M
            if (same or inside) and near:
                # The guide's name wins (it comes first); a position fills a gap or is averaged.
                if s.located and prev.located:
                    prev.lat, prev.lon = (prev.lat + s.lat) / 2, (prev.lon + s.lon) / 2
                elif s.located:
                    prev.lat, prev.lon = s.lat, s.lon
                prev.osm_ids |= s.osm_ids
                continue
        out.append(s)
    return out


def apply_guide(osm_lines: list[BrtLine], guide: list[dict]) -> list[BrtLine]:
    """Lines in the guide's order and with all its stations; OSM gives positions by name.

    An OSM stop the guide does not list stays in, placed where it fits along the line (the
    guide may be out of date); a guide station OSM lacks has no position yet.
    """
    rows: dict[int, list[tuple[int, str]]] = defaultdict(list)
    for r in guide:
        rows[int(r["line"])].append((int(r["seq"]), r["name_fa"].strip()))
    by_number = {l.number: l for l in osm_lines}
    out = []
    for number in sorted(set(rows) | set(by_number)):
        if number not in rows:
            out.append(by_number[number])
            continue
        unused = list(by_number[number].stops) if number in by_number else []
        names = _collapse_sides([name for _, name in sorted(rows[number])])
        # Fuzzy matches only where unambiguous both ways: an OSM stop that fits two of the
        # line's guide names ("ولیعصر" / "ولیعصر شمالی", "ولیعصر جنوبی") is placed by position instead.
        fits = {id(s): [n for n in names if _fits(n, s.name_fa)] for s in unused}
        ordered = []
        for name in names:
            exact = [s for s in unused if name_key(s.name_fa) == name_key(name)]
            fuzzy = [s for s in unused if s not in exact and fits[id(s)] == [name]]
            found = exact or fuzzy
            if len(found) > 1 and not all(osm.distance_m(a.lat, a.lon, b.lat, b.lon) <= MERGE_M for a in found for b in found):
                # Far apart ("پایانه آزادی" / "میدان آزادی"): the one with the very same full name.
                found = [m for m in found if osm.merge_key(osm.clean_name_fa(m.name_fa)) == osm.merge_key(osm.clean_name_fa(name))]
            # Several nodes for one guide station: its platforms (merged when close together).
            if found and all(osm.distance_m(a.lat, a.lon, b.lat, b.lon) <= MERGE_M for a in found for b in found):
                for m in found:
                    unused.remove(m)
                n = len(found)
                ordered.append(Stop(name, sum(m.lat for m in found) / n, sum(m.lon for m in found) / n,
                                    set().union(*(m.osm_ids for m in found))))
            else:
                ordered.append(Stop(name, None, None))
        for s in unused:
            _insert_by_position(ordered, s)
        out.append(BrtLine(number, _merge_neighbours(ordered)))
    return out


def parse(raw_file: Path = RAW_FILE) -> list[BrtLine]:
    data = json.loads(raw_file.read_text(encoding="utf-8"))
    nodes = {e["id"]: e for e in data["elements"] if e["type"] == "node"}
    relations = [e for e in data["elements"] if e["type"] == "relation"]

    by_number: dict[int, list[list[Stop]]] = defaultdict(list)   # ordered stop lists from relations
    loose: dict[int, list[Stop]] = defaultdict(list)            # named nodes outside relations
    in_relation: set[int] = set()

    def stop_of(node: dict) -> Stop | None:
        name = node.get("tags", {}).get("name", "")
        if not name:
            return None
        clean, _ = clean_name(name)
        return Stop(clean, node["lat"], node["lon"], {node["id"]}) if clean else None

    for rel in relations:
        ref = osm.normalize_ref(rel.get("tags", {}).get("ref", ""))
        if not ref.isdigit() or int(ref) not in TRUNK_REFS:
            continue
        number = int(ref) - 100
        ordered = []
        for m in rel.get("members", []):
            if m["type"] != "node" or m.get("role", "") not in ("stop", "platform", "stop_entry_only",
                                                                  "stop_exit_only", "platform_entry_only",
                                                                  "platform_exit_only"):
                continue
            node = nodes.get(m["ref"])
            stop = node and stop_of(node)
            if stop:
                in_relation.add(node["id"])
                ordered = _merge([stop], ordered) if ordered and osm.merge_key(ordered[-1].name_fa) == osm.merge_key(stop.name_fa) \
                    else ordered + [stop]
        if len(ordered) >= 2:
            by_number[number].append(ordered)

    for node in nodes.values():
        if node["id"] in in_relation:
            continue
        name = node.get("tags", {}).get("name", "")
        clean, number = clean_name(name)
        if number is None or not clean or not 1 <= number <= 10:
            continue
        loose[number].append(Stop(clean, node["lat"], node["lon"], {node["id"]}))

    lines = []
    for number in sorted(set(by_number) | set(loose)):
        chains = sorted(by_number.get(number, []), key=len, reverse=True)
        ordered: list[Stop] = []
        if chains:
            ordered = _merge(chains[0], [])
            # Other relations (often the opposite direction) only add stations the first lacks.
            for chain in chains[1:]:
                for s in chain:
                    if not any(osm.merge_key(t.name_fa) == osm.merge_key(s.name_fa)
                               and osm.distance_m(t.lat, t.lon, s.lat, s.lon) <= MERGE_M for t in ordered):
                        _insert_by_position(ordered, Stop(s.name_fa, s.lat, s.lon, set(s.osm_ids)))
                    else:
                        _merge([s], ordered)
        extras = _merge(loose.get(number, []), [])
        if not ordered:
            ordered = _order_along_axis(extras)
        else:
            for s in extras:
                if any(osm.merge_key(t.name_fa) == osm.merge_key(s.name_fa)
                       and osm.distance_m(t.lat, t.lon, s.lat, s.lon) <= MERGE_M for t in ordered):
                    _merge([s], ordered)
                else:
                    _insert_by_position(ordered, s)
        if len(ordered) >= 2:
            lines.append(BrtLine(number, ordered))
    return lines


def write_seed(lines: list[BrtLine], seed_dir: Path = SEED_DIR) -> dict[str, int]:
    """Writes the BRT seed; keeps existing station ids (matched by OSM node, then name + place)."""
    existing = read_csv(seed_dir / STATIONS_CSV)
    by_osm = {o: r for r in existing for o in (int(x) for x in r["osm_ids"].split(";") if x.strip())}
    rows = {int(r["id"]): r for r in existing}
    next_id = max([FIRST_STATION_ID - 1, *rows]) + 1
    # Lines of the stations already in the seed: a station without a position is known by line + name.
    route_line = {r["id"]: r["line_id"] for r in read_csv(seed_dir / ROUTES_CSV)}
    lines_of: dict[int, set[str]] = defaultdict(set)
    for r in read_csv(seed_dir / ROUTE_STOPS_CSV):
        lines_of[int(r["station_id"])].add(route_line.get(r["route_id"], ""))

    def station_id(stop: Stop, line_id: str) -> int:
        nonlocal next_id
        row = next((by_osm[o] for o in stop.osm_ids if o in by_osm), None)
        if row is None and stop.located:
            # The very same name within a platform's reach: the same station (interchanges of BRT
            # lines too). Full names here: "پایانه آزادی" and "میدان آزادی" are two stops.
            full = lambda n: osm.merge_key(osm.clean_name_fa(n))
            row = next((r for r in rows.values() if full(r["name_fa"]) == full(stop.name_fa)
                        and r["lat"] and osm.distance_m(float(r["lat"]), float(r["lon"]), stop.lat, stop.lon) <= MERGE_M), None)
        if row is None:
            # Without a position the name alone is not enough across lines (two "طالقانی"s exist).
            row = next((r for r in rows.values() if name_key(r["name_fa"]) == name_key(stop.name_fa)
                        and line_id in lines_of.get(int(r["id"]), set())), None)
        if row is None:
            row = {"id": str(next_id), "name_fa": stop.name_fa, "name_en": "",
                   "lat": f"{stop.lat:.6f}" if stop.located else "", "lon": f"{stop.lon:.6f}" if stop.located else "",
                   "underground": "0", "osm_ids": ""}
            rows[next_id] = row
            next_id += 1
        elif stop.located and not row["lat"]:
            row["lat"], row["lon"] = f"{stop.lat:.6f}", f"{stop.lon:.6f}"
        lines_of[int(row["id"])].add(line_id)
        ids = {int(x) for x in row["osm_ids"].split(";") if x.strip()} | stop.osm_ids
        row["osm_ids"] = ";".join(str(o) for o in sorted(ids))
        return int(row["id"])

    line_rows, routes, stops = [], [], []
    manual = {r["id"]: r for r in read_csv(seed_dir / LINES_CSV)}
    for line in lines:
        line_id = f"brt-{line.number}"
        fa = str(line.number).translate(_TO_PERSIAN)
        line_rows.append(manual.get(line_id) or {
            "id": line_id, "ref": f"BRT{line.number}", "network": NETWORK,
            "name_fa": f"تندرو {fa}", "name_en": f"BRT {line.number}",
            "color": COLORS.get(line.number, "#607D8B"),
        })
        ids = [station_id(s, line_id) for s in line.stops]
        # Never the same station twice in a row (a self-loop would break the route graph).
        ids = [sid for i, sid in enumerate(ids) if i == 0 or sid != ids[i - 1]]
        # Buses run both ways along the same stations.
        for suffix, seq in (("a", ids), ("b", ids[::-1])):
            terminus = rows[seq[-1]]
            route_id = f"{line_id}:{suffix}"
            routes.append({"id": route_id, "line_id": line_id, "osm_id": "",
                           "name_fa": f"به سمت {terminus['name_fa']}", "name_en": f"towards {terminus['name_en'] or terminus['name_fa']}"})
            stops.extend({"route_id": route_id, "seq": n, "station_id": sid} for n, sid in enumerate(seq))

    write_csv(seed_dir / LINES_CSV, LINE_FIELDS, line_rows)
    write_csv(seed_dir / STATIONS_CSV, STATION_FIELDS, [rows[k] for k in sorted(rows)])
    write_csv(seed_dir / ROUTES_CSV, ROUTE_FIELDS, routes)
    write_csv(seed_dir / ROUTE_STOPS_CSV, ROUTE_STOP_FIELDS, stops)
    return {"lines": len(line_rows), "stations": len(rows), "routes": len(routes), "route_stops": len(stops)}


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


# --------------------------------------------------------------------------- official stops (mytehran.ir)

OFFICIAL_FILE = paths.DATA / "official" / "brt_stops_mytehran.json"
#: Two platforms named by their side of the street ("شیان غربی" / "شیان شرقی") closer than
#: this are one station; "انقلاب شمالی" / "انقلاب جنوبی" on line 7 are two, farther apart.
SIDES_MERGE_M = 120
_SIDE = re.compile(r"\s+(شرقی|غربی|شمالی|جنوبی)$")
_DEST = re.compile(r"\s*(مقصد|تخلیه|رضوان الله تعالی علیه)\s*$")
_POINT = re.compile(r"POINT\s*\(\s*([0-9.]+)\s+([0-9.]+)\s*\)")


def _official_name(name: str) -> str:
    """'پایانه علم و صنعت پایانه خاوران' (the platform towards Khavaran) -> 'پایانه علم و صنعت';
    'پایانه شهید افشارمقصد' -> 'پایانه شهید افشار'."""
    name = _DEST.sub("", re.sub(r"مقصد\s*$", "", name.strip())).strip()
    if name.count("پایانه") >= 2:
        name = "پایانه" + name.split("پایانه")[1]
    return osm.clean_name_fa(name.strip())


def parse_official(path: Path = OFFICIAL_FILE) -> list[BrtLine]:
    """BRT stations per line from the city's GIS layer: one record per platform with its
    position; codes 10N and 90N are BRT line N (other codes are ordinary buses using the
    stop). No order - the guide gives it."""
    if not path.exists():
        return []
    raw = json.loads(path.read_text(encoding="utf-8"))
    per_line: dict[int, list[Stop]] = defaultdict(list)
    for rec in raw.get("stops", raw if isinstance(raw, list) else []):
        m = _POINT.search(rec.get("wkT_Geometry") or "")
        if not m or not rec.get("name"):
            continue
        lon, lat = float(m.group(1)), float(m.group(2))
        name = _official_name(rec["name"])
        numbers = set()
        for code in re.split(r"[-,،\s]+", rec.get("lineStation") or ""):
            if code.isdigit() and (101 <= int(code) <= 110 or 901 <= int(code) <= 910):
                numbers.add(int(code) % 100)
        for n in numbers:
            per_line[n].append(Stop(name, lat, lon))
    lines = []
    for n in sorted(per_line):
        stops = _merge(per_line[n], [])
        lines.append(BrtLine(n, _merge_sides(stops)))
    return lines


def _merge_sides(stops: list[Stop]) -> list[Stop]:
    """Platforms named by side of the street become one station named without the side."""
    out: list[Stop] = []
    for s in stops:
        base = _SIDE.sub("", s.name_fa)
        twin = next((t for t in out if _SIDE.sub("", t.name_fa) == base and t.name_fa != s.name_fa
                     and osm.distance_m(t.lat, t.lon, s.lat, s.lon) <= SIDES_MERGE_M), None)
        if twin is None:
            out.append(s)
        else:
            twin.name_fa = base
            twin.lat, twin.lon = (twin.lat + s.lat) / 2, (twin.lon + s.lon) / 2
            twin.osm_ids |= s.osm_ids
    return out


def combine(primary: list[BrtLine], secondary: list[BrtLine]) -> list[BrtLine]:
    """Stops of both sources per line; a secondary stop the primary already has (same name,
    within a platform's reach) only refines nothing - the primary's position is kept."""
    by = {l.number: BrtLine(l.number, list(l.stops)) for l in primary}
    for l in secondary:
        line = by.setdefault(l.number, BrtLine(l.number, []))
        for s in l.stops:
            if not any(osm.merge_key(t.name_fa) == osm.merge_key(s.name_fa)
                       and osm.distance_m(t.lat, t.lon, s.lat, s.lon) <= MERGE_M for t in line.stops):
                line.stops.append(s)
    return [by[n] for n in sorted(by)]
