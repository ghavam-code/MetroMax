"""Writes the BRT seed CSVs, keeping the ids of the stations already there."""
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
from .common import BrtLine, COLORS, FIRST_STATION_ID, MERGE_M, NETWORK, SEED_DIR, Stop, _TO_PERSIAN, name_key


def write_seed(lines: list[BrtLine], seed_dir: Path = SEED_DIR) -> dict[str, int]:
    """Writes the BRT seed; keeps existing station ids (matched by OSM node, then name + place)."""
    if (seed_dir / "patterns.csv").exists():
        raise ValueError("Directional BRT seed: use the workbook importer")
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
            "name_fa": f"BRT {fa}", "name_en": f"BRT {line.number}",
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
