"""Download metro lines and stations from OpenStreetMap and turn them into seed rows.

OSM model used here (public_transport v2):
  route relation  -> ordered members with role "stop*" = stop_position nodes
  stop_area       -> groups a stop_position with its station node
Several station nodes (one per line at an interchange) are merged into one
physical station by name + distance.
"""

import json
import math
import re
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path

from . import paths

ENDPOINTS = (
    "https://overpass-api.de/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
)

# Greater Tehran incl. Karaj, Parand and the airport.
BBOX = (35.40, 50.85, 35.90, 51.75)

# Networks downloaded from OSM.
NETWORKS = ("متروی تهران", "مترو کرج")
# Networks turned into lines. Karaj line 2 is mostly "inactive_stop" in OSM
# (under construction); add it here once it is in service.
INCLUDED_NETWORKS = {"متروی تهران": "tehran"}

# Station nodes of the same name closer than this are one physical station.
MERGE_DISTANCE_M = 700

LINE_NAMES_FA = {"tehran": "متروی تهران"}
NAMED_COLORS = {"yellow": "#F8C300", "red": "#E0001B", "green": "#008033", "blue": "#003380"}

USER_AGENT = "MetroMax-tools/0.1 (station seed builder)"
RAW_FILE = paths.OSM_RAW / "tehran_metro.json"


# --------------------------------------------------------------------------- download

def build_query(bbox=BBOX, networks=NETWORKS) -> str:
    s, w, n, e = bbox
    net = "|".join(networks)
    return f"""
[out:json][timeout:180];
rel["route"~"^(subway|train|light_rail)$"]["network"~"^({net})$"]({s},{w},{n},{e})->.routes;
.routes out body;
node(r.routes)->.members;
.members out body;
rel(bn.members)["public_transport"="stop_area"]->.areas;
.areas out body;
node(r.areas)->.areaNodes;
.areaNodes out body;
"""


def fetch(out_file: Path = RAW_FILE, query: str | None = None, retries: int = 2) -> Path:
    """Run the Overpass query and store the raw JSON response."""
    body = urllib.parse.urlencode({"data": query or build_query()}).encode()
    last_error: Exception | None = None
    for attempt in range(retries + 1):
        for endpoint in ENDPOINTS:
            req = urllib.request.Request(endpoint, data=body, headers={"User-Agent": USER_AGENT})
            try:
                with urllib.request.urlopen(req, timeout=240) as resp:
                    raw = resp.read()
                data = json.loads(raw)
                if "elements" not in data:
                    raise ValueError(f"unexpected response from {endpoint}")
                out_file.parent.mkdir(parents=True, exist_ok=True)
                out_file.write_bytes(raw)
                print(f"OSM: {len(data['elements'])} elements from {endpoint} -> {out_file}")
                return out_file
            except (urllib.error.URLError, TimeoutError, ValueError) as exc:
                print(f"OSM: {endpoint} failed: {exc}")
                last_error = exc
        time.sleep(5 * (attempt + 1))
    raise RuntimeError(f"all Overpass endpoints failed: {last_error}")


# --------------------------------------------------------------------------- parse

@dataclass
class OsmStation:
    """One physical station after merging per-line OSM nodes."""
    name_fa: str
    name_en: str
    lat: float
    lon: float
    osm_ids: set[int] = field(default_factory=set)
    underground: int | None = None


@dataclass
class OsmRoute:
    osm_id: int
    line_key: str           # e.g. "tehran-1"
    line_ref: str
    network: str
    name_fa: str
    name_en: str
    color: str
    stations: list[int]     # indexes into the parsed station list


@dataclass
class ParsedOsm:
    stations: list[OsmStation]
    routes: list[OsmRoute]


_PREFIX_FA = re.compile(r"^\s*(ایستگاه\s+)?(مترو\s+)?")
_SUFFIX_EN = re.compile(r"\s*(metro|subway)?\s*station\s*$", re.IGNORECASE)
_PERSIAN_DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789")


def clean_name_fa(name: str) -> str:
    name = _PREFIX_FA.sub("", name or "").strip()
    return name.replace("ي", "ی").replace("ك", "ک")


def clean_name_en(name: str) -> str:
    return _SUFFIX_EN.sub("", name or "").strip()


def merge_key(name_fa: str) -> str:
    """Spelling-insensitive key used to merge interchange nodes."""
    return re.sub(r"[\s‌\-‌]", "", name_fa)


def normalize_ref(ref: str) -> str:
    return (ref or "").translate(_PERSIAN_DIGITS).strip()


def normalize_color(color: str | None) -> str:
    if not color:
        return "#888888"
    color = color.strip()
    if color.startswith("#") and len(color) in (4, 7):
        if len(color) == 4:
            color = "#" + "".join(c * 2 for c in color[1:])
        return color.upper()
    return NAMED_COLORS.get(color.lower(), "#888888")


def distance_m(lat1, lon1, lat2, lon2) -> float:
    r = 6_371_000
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(math.sqrt(a))


def _is_underground(tags: dict) -> int | None:
    if tags.get("location") == "underground":
        return 1
    layer = tags.get("layer")
    if layer and layer.lstrip("-").isdigit():
        return 1 if int(layer) < 0 else 0
    return None


def _first_known(*values):
    return next((v for v in values if v is not None), None)


def parse(raw_file: Path = RAW_FILE) -> ParsedOsm:
    data = json.loads(raw_file.read_text(encoding="utf-8"))
    nodes = {e["id"]: e for e in data["elements"] if e["type"] == "node"}
    relations = [e for e in data["elements"] if e["type"] == "relation"]
    areas = [r for r in relations if r["tags"].get("public_transport") == "stop_area"]

    area_of_node: dict[int, dict] = {}
    for area in areas:
        for m in area["members"]:
            if m["type"] == "node":
                area_of_node.setdefault(m["ref"], area)

    stations: list[OsmStation] = []
    by_key: dict[str, list[int]] = defaultdict(list)

    def station_for_stop(stop: dict) -> int:
        """Resolve a stop_position node to a merged physical station index."""
        area = area_of_node.get(stop["id"])
        node = stop
        if area:
            candidates = [nodes[m["ref"]] for m in area["members"]
                          if m["type"] == "node" and m["ref"] in nodes]
            station_nodes = [n for n in candidates if n.get("tags", {}).get("railway") == "station"]
            station_nodes.sort(key=lambda n: n["tags"].get("public_transport") != "station")
            if station_nodes:
                node = station_nodes[0]
        tags = node.get("tags", {})
        area_tags = area["tags"] if area else {}
        name_fa = clean_name_fa(tags.get("name:fa") or tags.get("name") or area_tags.get("name", ""))
        name_en = clean_name_en(tags.get("name:en") or area_tags.get("name:en") or "")
        key = merge_key(name_fa)
        for idx in by_key[key]:
            s = stations[idx]
            if distance_m(s.lat, s.lon, node["lat"], node["lon"]) <= MERGE_DISTANCE_M:
                s.osm_ids.update({node["id"], stop["id"]})
                if not s.name_en and name_en:
                    s.name_en = name_en
                if s.underground is None:
                    s.underground = _first_known(_is_underground(tags), _is_underground(stop.get("tags", {})))
                return idx
        stations.append(OsmStation(
            name_fa=name_fa, name_en=name_en, lat=node["lat"], lon=node["lon"],
            osm_ids={node["id"], stop["id"]},
            underground=_first_known(_is_underground(tags), _is_underground(stop.get("tags", {}))),
        ))
        by_key[key].append(len(stations) - 1)
        return len(stations) - 1

    routes: list[OsmRoute] = []
    for rel in relations:
        tags = rel["tags"]
        if tags.get("type") != "route" or tags.get("network") not in INCLUDED_NETWORKS:
            continue
        stops = [nodes[m["ref"]] for m in rel["members"]
                 if m["type"] == "node" and m["role"] in ("stop", "stop_entry_only", "stop_exit_only")
                 and m["ref"] in nodes]
        seq: list[int] = []
        for stop in stops:
            idx = station_for_stop(stop)
            if not seq or seq[-1] != idx:
                seq.append(idx)
        if len(seq) < 2:
            continue
        ref = normalize_ref(tags.get("ref", ""))
        prefix = INCLUDED_NETWORKS[tags["network"]]
        routes.append(OsmRoute(
            osm_id=rel["id"], line_key=f"{prefix}-{ref}", line_ref=ref, network=tags["network"],
            name_fa=tags.get("name", f"خط {ref}"), name_en=tags.get("name:en", f"Line {ref}"),
            color=normalize_color(tags.get("colour")), stations=seq,
        ))

    # The same direction is sometimes mapped twice; keep the newest relation.
    unique: dict[tuple, OsmRoute] = {}
    for route in sorted(routes, key=lambda r: r.osm_id):
        unique[(route.line_key, tuple(route.stations))] = route
    return ParsedOsm(stations=stations, routes=sorted(unique.values(), key=lambda r: (r.line_key, r.osm_id)))
