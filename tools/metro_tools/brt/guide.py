"""Puts each line's stops in the order of the hand-kept guide (data/seed/brt/guide_order.csv)."""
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
from .common import BrtLine, MERGE_M, Stop, _fits, _words, name_key
from .parse import _insert_by_position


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
