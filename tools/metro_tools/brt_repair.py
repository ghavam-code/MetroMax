"""Repairs the BRT seed after `fetch-brt` (command `repair-brt`, also run at the end of `fetch-brt`).

The guide gives the order of the stops and the city's GIS layer / OSM their positions, and the two do not
always meet: stations without a position break a line on the map, and a pair of stops in the wrong order
makes it zigzag. Three steps, all on data/seed/brt/*.csv, safe to run again:

1. a stop listed twice under two spellings is dropped (DUPLICATES);
2. a station without a position gets one from a real source - the same stop on another BRT line, the
   city's GIS layer by name (any line code), or an OSM bus stop of that name (data/osm_raw/brt_names.json,
   fetched once) - but only when it lies where the route passes: within MAX_HOP_M per stop of its
   located neighbours. Nothing is invented; what no source knows stays empty (the app then draws it
   between its neighbours);
3. two neighbouring stops are swapped when that shortens the way through them by a quarter or more.
"""
from __future__ import annotations

import json
from collections import defaultdict

from . import brt, osm, paths
from .seed import ROUTE_STOP_FIELDS, ROUTE_STOPS_CSV, STATION_FIELDS, STATIONS_CSV, read_csv, write_csv

NAMES_FILE = paths.OSM_RAW / "brt_names.json"
#: Farther than this per stop from a located neighbour, a candidate is another place of the same name.
MAX_HOP_M = 1500.0
#: A swap must shorten the local way to this share of it.
SWAP_GAIN = 0.75
#: (line, name) listed a second time under another spelling of a stop already there.
DUPLICATES = {("brt-10", "شهرداری منطقه ۱۸")}


def _key(name: str) -> str:
    """Names compared loosely: 'ایستگاه X', 'شهید X' and 'X' are one stop."""
    k = brt.name_key(name)
    for prefix in (brt.name_key("ایستگاه"), brt.name_key("شهید")):
        if k.startswith(prefix) and len(k) > len(prefix) + 1:
            k = k[len(prefix):]
    return k


def fetch_names(names: list[str]) -> list[dict]:
    """OSM bus stops in Tehran whose name contains one of [names]; kept in NAMES_FILE."""
    rx = "|".join(sorted(set(names)))
    s, w, n, e = brt.BBOX
    q = (f'[out:json][timeout:120];(node["highway"="bus_stop"]["name"~"{rx}"]({s},{w},{n},{e});'
         f'node["public_transport"~"platform|stop_position|station"]["name"~"{rx}"]({s},{w},{n},{e}););out body;')
    elements = brt._query(q, attempts=3, timeout=150)
    NAMES_FILE.parent.mkdir(parents=True, exist_ok=True)
    NAMES_FILE.write_text(json.dumps(elements, ensure_ascii=False), encoding="utf-8")
    return elements


def _candidates(stations: dict[int, dict]) -> dict[str, list[tuple[float, float, str]]]:
    """name key -> positions known for that name, with their source."""
    out: dict[str, list[tuple[float, float, str]]] = defaultdict(list)
    for row in stations.values():
        if row["lat"]:
            out[_key(row["name_fa"])].append((float(row["lat"]), float(row["lon"]), "brt"))
    if brt.OFFICIAL_FILE.exists():
        raw = json.loads(brt.OFFICIAL_FILE.read_text(encoding="utf-8"))
        for rec in raw.get("stops", raw) if isinstance(raw, dict) else raw:
            m = brt._POINT.search(rec.get("wkT_Geometry") or "")
            if m and rec.get("name"):
                name = brt._SIDE.sub("", brt._official_name(rec["name"]))
                out[_key(name)].append((float(m.group(2)), float(m.group(1)), "official"))
    if NAMES_FILE.exists():
        for e in json.loads(NAMES_FILE.read_text(encoding="utf-8")):
            name = (e.get("tags") or {}).get("name")
            if name and "lat" in e and "مترو" not in name:      # a metro entrance is not the bus stop
                out[_key(name)].append((e["lat"], e["lon"], "osm"))
    return out


def repair(seed_dir=brt.SEED_DIR, fetch: bool = False) -> dict:
    if (seed_dir / "patterns.csv").exists():
        raise ValueError("Directional BRT seed: use the workbook importer")
    stations = {int(r["id"]): r for r in read_csv(seed_dir / STATIONS_CSV)}
    line_of = {r["id"]: r["line_id"] for r in read_csv(seed_dir / "routes.csv")}
    routes: dict[str, list[int]] = defaultdict(list)
    for r in sorted(read_csv(seed_dir / ROUTE_STOPS_CSV), key=lambda r: (r["route_id"], int(r["seq"]))):
        routes[r["route_id"]].append(int(r["station_id"]))
    forward = {rid: seq for rid, seq in routes.items() if rid.endswith(":a")}
    report = {"dropped": [], "placed": [], "swapped": [], "still_without_position": []}

    # 1. duplicates
    for rid, seq in forward.items():
        for sid in list(seq):
            if (line_of[rid], stations[sid]["name_fa"]) in DUPLICATES:
                seq.remove(sid)
                report["dropped"].append(f"{line_of[rid]} {stations[sid]['name_fa']}")

    def pos(sid: int):
        row = stations[sid]
        return (float(row["lat"]), float(row["lon"])) if row["lat"] else None

    # 2. positions from real sources, checked against the route
    missing = [sid for seq in forward.values() for sid in seq if pos(sid) is None]
    if fetch and missing:
        fetch_names([stations[sid]["name_fa"] for sid in missing])
    known = _candidates(stations)

    def neighbours(seq: list[int], i: int) -> list[tuple[int, tuple[float, float]]]:
        """The nearest located stop on each side, with how many stops away it is."""
        out = []
        for step in (-1, 1):
            j = i + step
            while 0 <= j < len(seq):
                if pos(seq[j]) is not None:
                    out.append((abs(j - i), pos(seq[j])))
                    break
                j += step
        return out

    changed = True
    while changed:
        changed = False
        for rid, seq in forward.items():
            for i, sid in enumerate(seq):
                if pos(sid) is not None:
                    continue
                near = neighbours(seq, i)
                options = known.get(_key(stations[sid]["name_fa"]), [])
                if not near:
                    continue
                scored = sorted((max(osm.distance_m(la, lo, p[0], p[1]) / k for k, p in near), la, lo, src) for la, lo, src in options)
                if scored and scored[0][0] <= MAX_HOP_M:
                    _, la, lo, src = scored[0]
                    stations[sid]["lat"], stations[sid]["lon"] = f"{la:.6f}", f"{lo:.6f}"
                    report["placed"].append(f"{line_of[rid]} {stations[sid]['name_fa']} ({src})")
                    changed = True
        # A line with no located stop at all starts from a stop whose name has one single known place.
        if not changed:
            for rid, seq in forward.items():
                if any(pos(s) is not None for s in seq):
                    continue
                for sid in seq:
                    options = [o for o in known.get(_key(stations[sid]["name_fa"]), []) if o[2] != "osm"]
                    spread = max((osm.distance_m(a[0], a[1], b[0], b[1]) for a in options for b in options), default=0)
                    if options and spread <= brt.MERGE_M * 4:
                        stations[sid]["lat"], stations[sid]["lon"] = f"{options[0][0]:.6f}", f"{options[0][1]:.6f}"
                        report["placed"].append(f"{line_of[rid]} {stations[sid]['name_fa']} ({options[0][2]}, anchor)")
                        changed = True
                        break

    # 3. order: swap two neighbours when the way through them gets clearly shorter
    def d(a: int, b: int) -> float:
        pa, pb = pos(a), pos(b)
        return osm.distance_m(pa[0], pa[1], pb[0], pb[1])

    for rid, seq in forward.items():
        again = True
        while again:
            again = False
            for i in range(len(seq) - 3):
                a, b, c, e = seq[i:i + 4]
                if any(pos(s) is None for s in (a, b, c, e)):
                    continue
                now, swapped = d(a, b) + d(b, c) + d(c, e), d(a, c) + d(c, b) + d(b, e)
                if swapped < now * SWAP_GAIN:
                    seq[i + 1], seq[i + 2] = c, b
                    report["swapped"].append(f"{line_of[rid]} {stations[b]['name_fa']} <-> {stations[c]['name_fa']}")
                    again = True

    rows = []
    for rid, seq in forward.items():
        for suffix, order in (("a", seq), ("b", seq[::-1])):
            rows.extend({"route_id": rid[:-1] + suffix, "seq": n, "station_id": sid} for n, sid in enumerate(order))
    used = {r["station_id"] for r in rows}
    report["still_without_position"] = [f"{stations[s]['name_fa']}" for s in sorted(used) if pos(s) is None]
    write_csv(seed_dir / STATIONS_CSV, STATION_FIELDS, [stations[k] for k in sorted(stations)])
    write_csv(seed_dir / ROUTE_STOPS_CSV, ROUTE_STOP_FIELDS, rows)
    return report
