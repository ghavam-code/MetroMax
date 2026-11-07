"""Administrative borders for the live map: Tehran province, Alborz province and the cities of
both (Tehran, Karaj, Shahriar, Parand, Pardis ...), from OpenStreetMap -> assets/map/boundaries.bin.

  python -m metro_tools fetch-boundaries

File: zlib( JSON ) of {"v":1,"items":[{"k":"province"|"city","n":name,"w":[ [lat0*1e5,lon0*1e5, dlat,dlon, ...], ...]}]}
(each way: first point absolute, the rest deltas, all in 1e-5 degrees).
"""

import json
import time
import zlib
from pathlib import Path

from . import paths
from .basemap import simplify, xy
from .brt import _query as overpass

RAW = paths.OSM_RAW / "boundaries"
ASSET = paths.ANDROID_APP / "src" / "main" / "assets" / "map" / "boundaries.bin"
BBOX = (34.9, 50.2, 36.4, 52.4)           # Tehran and Alborz provinces, with a margin
TOLERANCE_M = {"province": 300.0, "city": 90.0}


def fetch() -> None:
    RAW.mkdir(parents=True, exist_ok=True)
    s, w, n, e = BBOX
    jobs = {
        "province": f'[out:json][timeout:240];relation["boundary"="administrative"]["admin_level"="4"]({s},{w},{n},{e});out geom;',
        # towns whose border OSM does not tag as place=city/town (Pardis ...)
        "extra": f'[out:json][timeout:240];relation["boundary"="administrative"]["name"~"^(شهر )?(پردیس|بومهن|رودهن|لواسان|آبسرد|آبعلی|دماوند|فشم|گلستان|صالح آباد|بهارستان|نصیرشهر|چهاردانگه|شاهدشهر|وحیدیه|صباشهر|گلدشت|فرون آباد)$"]({s},{w},{n},{e});out geom;',
        "city": f'[out:json][timeout:240];relation["boundary"="administrative"]["place"~"^(city|town)$"]({s},{w},{n},{e});out geom;',
    }
    for name, query in jobs.items():
        out = RAW / f"{name}.json"
        if out.exists():
            continue
        elements = overpass(query, attempts=4, timeout=300)
        out.write_text(json.dumps({"elements": elements}, ensure_ascii=False), encoding="utf-8")
        print(f"boundaries {name}: {len(elements)} relations")
        time.sleep(5)


def _name(tags: dict) -> str:
    return tags.get("name") or tags.get("name:fa") or tags.get("name:en") or ""


def build() -> dict:
    items = []
    seen = set()
    counts = {"province": 0, "city": 0}
    for kind, file in (("province", "province"), ("city", "city"), ("city", "extra")):
        raw = json.loads((RAW / f"{file}.json").read_text(encoding="utf-8"))
        for rel in raw["elements"]:
            tags = rel.get("tags", {})
            name = _name(tags)
            en = (tags.get("name:en") or "").lower()
            if kind == "province" and not any(k in en or k in name for k in ("tehran", "alborz", "تهران", "البرز")):
                continue                    # neighbouring provinces inside the box are not wanted
            if not name or (kind, name) in seen:
                continue
            seen.add((kind, name))
            ways = []
            for m in rel.get("members", []):
                if m.get("type") != "way" or not m.get("geometry"):
                    continue
                pts = [(p["lat"], p["lon"]) for p in m["geometry"]]
                flat = simplify([xy(la, lo) for la, lo in pts], TOLERANCE_M[kind])
                # simplify() returned plane points; map them back to the original lat/lon by index search
                keep = []
                plane = [xy(la, lo) for la, lo in pts]
                j = 0
                for q in flat:
                    while plane[j] != q:
                        j += 1
                    keep.append(pts[j])
                if len(keep) < 2:
                    continue
                enc = [round(keep[0][0] * 1e5), round(keep[0][1] * 1e5)]
                prev = enc[:]
                for la, lo in keep[1:]:
                    cur = [round(la * 1e5), round(lo * 1e5)]
                    enc += [cur[0] - prev[0], cur[1] - prev[1]]
                    prev = cur
                ways.append(enc)
            if ways:
                items.append({"k": kind, "n": name, "w": ways})
                counts[kind] += 1
    blob = zlib.compress(json.dumps({"v": 1, "items": items}, separators=(",", ":")).encode("utf-8"), 9)
    ASSET.parent.mkdir(parents=True, exist_ok=True)
    ASSET.write_bytes(blob)
    return {**counts, "bytes": len(blob), "names": [i["n"] for i in items]}
