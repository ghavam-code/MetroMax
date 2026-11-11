"""The city's own GIS layer of BRT platforms (mytehran.ir): positions per line, merged with OSM."""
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
from .common import BrtLine, MERGE_M, Stop
from .parse import _merge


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
