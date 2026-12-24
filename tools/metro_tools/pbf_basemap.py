"""The street maps from a downloaded OSM extract (e.g. Geofabrik's iran-latest.osm.pbf) instead of Overpass: one local
pass over the file gives every city's roads and place names in minutes, where Overpass takes hours tile by tile.

  basemap-pbf <file.osm.pbf> [--city slug ...] [--install]

For each city it writes the same raw files fetch-basemap does (<layer>_00.json, places.json) under
work/basemap_pbf/<slug>/ and packs them with basemap.build into work/basemap_pbf/<slug>.bin. --install also copies
the .bin over the app's asset (assets/map/<slug>.bin), so the map the app ships comes from this file.
"""

import json
import shutil
from pathlib import Path

import osmium

from . import basemap, cities, paths

OUT_DIR = paths.REPO / "work" / "basemap_pbf"


def _inside(box, lat, lon) -> bool:
    s, w, n, e = box
    return s <= lat <= n and w <= lon <= e


MARGIN_DEG = 0.01    # about 1 km past the box: a road leaving the city is kept only that far


def _clip(geom: list, box) -> list[list]:
    """The parts of a way inside [box] (plus the margin), each with one point beyond at both ends so it reaches the
    edge: a motorway leaving the city is not packed for its whole length."""
    s, w, n, e = box
    grown = (s - MARGIN_DEG, w - MARGIN_DEG, n + MARGIN_DEG, e + MARGIN_DEG)
    inside = [_inside(grown, g["lat"], g["lon"]) for g in geom]
    runs, i = [], 0
    while i < len(geom):
        if not inside[i]:
            i += 1
            continue
        j = i
        while j + 1 < len(geom) and inside[j + 1]:
            j += 1
        run = geom[max(i - 1, 0): min(j + 2, len(geom))]
        if len(run) >= 2:
            runs.append(run)
        i = j + 1
    return runs


def extract(pbf: Path, chosen: list) -> dict:
    layer_of = {v: name for name, values, _ in basemap.LAYERS for v in values}
    found = {c.slug: {name: [] for name, _, _ in basemap.LAYERS} for c in chosen}
    places = {c.slug: [] for c in chosen}
    proc = (osmium.FileProcessor(str(pbf), osmium.osm.NODE | osmium.osm.WAY)
            .with_locations()
            .with_filter(osmium.filter.KeyFilter("highway", "place")))
    for obj in proc:
        if obj.is_way():
            layer = layer_of.get(obj.tags.get("highway", ""))
            if not layer:
                continue
            geom = []
            for nd in obj.nodes:
                if nd.location.valid():
                    geom.append({"lat": nd.location.lat, "lon": nd.location.lon})
            if len(geom) < 2:
                continue
            for c in chosen:
                for run in _clip(geom, c.bbox):
                    found[c.slug][layer].append({"type": "way", "id": obj.id, "geometry": run})
        elif obj.is_node():
            kind, name = obj.tags.get("place"), obj.tags.get("name")
            if kind in basemap.PLACES and name and obj.location.valid():
                lat, lon = obj.location.lat, obj.location.lon
                for c in chosen:
                    if _inside(c.bbox, lat, lon):
                        tags = {"place": kind, "name": name}
                        name_en = obj.tags.get("name:en")
                        if name_en:
                            tags["name:en"] = name_en
                        places[c.slug].append({"type": "node", "lat": lat, "lon": lon, "tags": tags})
    result = {}
    for c in chosen:
        raw = OUT_DIR / c.slug
        raw.mkdir(parents=True, exist_ok=True)
        for layer, ways in found[c.slug].items():
            (raw / f"{layer}_00.json").write_text(json.dumps({"elements": ways}, ensure_ascii=False), encoding="utf-8")
        (raw / "places.json").write_text(json.dumps({"elements": places[c.slug]}, ensure_ascii=False), encoding="utf-8")
        counts = basemap.build(c, raw_dir=raw, out=OUT_DIR / f"{c.slug}.bin")
        result[c.slug] = counts
    return result


def borders(pbf: Path, chosen: list) -> dict:
    """A city's own border (cities.City.towns) from the extract, written as the raw file fetch-boundaries would
    (borders_raw_dir/city.json: relations with their ways' geometry) and packed by boundaries.build.
    Tehran's borders (both provinces and every town) stay with fetch-boundaries."""
    import re

    from . import boundaries
    want = {c.slug: re.compile(rf"^(شهر )?({c.towns})$") for c in chosen if c.towns}
    rels: dict[str, list] = {slug: [] for slug in want}
    way_ids: set[int] = set()
    for rel in osmium.FileProcessor(str(pbf), osmium.osm.RELATION).with_filter(osmium.filter.KeyFilter("boundary")):
        if rel.tags.get("boundary") != "administrative":
            continue
        name = rel.tags.get("name", "")
        for slug, pattern in want.items():
            if pattern.match(name):
                members = [m.ref for m in rel.members if m.type == "w"]
                rels[slug].append({"type": "relation", "id": rel.id, "tags": dict(rel.tags), "members": members})
                way_ids.update(members)
    geom: dict[int, list] = {}
    if way_ids:
        for way in osmium.FileProcessor(str(pbf), osmium.osm.NODE | osmium.osm.WAY).with_locations():
            if way.is_way() and way.id in way_ids:
                geom[way.id] = [{"lat": n.location.lat, "lon": n.location.lon} for n in way.nodes if n.location.valid()]
    result = {}
    for c in chosen:
        if c.slug not in rels:
            continue
        keep = []
        for r in rels[c.slug]:
            ways = [{"type": "way", "geometry": geom[w]} for w in r["members"] if len(geom.get(w, [])) >= 2]
            # same-named places elsewhere in Iran: keep only a border that reaches into this city's box
            if any(_inside(c.bbox, p["lat"], p["lon"]) for m in ways for p in m["geometry"]):
                keep.append({**r, "members": ways})
        c.borders_raw_dir.mkdir(parents=True, exist_ok=True)
        (c.borders_raw_dir / "city.json").write_text(json.dumps({"elements": keep}, ensure_ascii=False), encoding="utf-8")
        result[c.slug] = boundaries.build(c)
    return result


def run(pbf: str, slugs: list[str] | None, install: bool, with_borders: bool = False) -> dict:
    chosen = [cities.of(s) for s in slugs] if slugs else list(cities.ALL)
    result = extract(Path(pbf), chosen)
    if install:
        for c in chosen:
            shutil.copyfile(OUT_DIR / f"{c.slug}.bin", c.roads_path)
    if with_borders:
        for slug, counts in borders(Path(pbf), [c for c in chosen if c is not cities.TEHRAN]).items():
            result[slug + " borders"] = counts
    return result
