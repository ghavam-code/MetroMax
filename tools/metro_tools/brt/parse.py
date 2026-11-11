"""Reads the downloaded OSM file into lines of stops (platforms of both directions merged, ordered along the corridor)."""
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
from .common import BrtLine, MERGE_M, RAW_FILE, Stop, TRUNK_REFS, _xy, clean_name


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
