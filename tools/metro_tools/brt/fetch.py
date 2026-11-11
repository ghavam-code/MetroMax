"""Downloads the BRT relations and stop nodes from OpenStreetMap (Overpass)."""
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
from .common import BBOX, KNOWN_RELATIONS, RAW_FILE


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
