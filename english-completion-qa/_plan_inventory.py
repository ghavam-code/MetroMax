"""Plan-only inventory of public English coverage. Does not read private data."""
from __future__ import annotations

import csv
import json
import re
import sqlite3
import struct
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SEED = ROOT / "data" / "seed"
ASSETS = ROOT / "android" / "app" / "src" / "main" / "assets"
PERSIAN = re.compile(r"[\u0600-\u06FF]")
ARABIC = re.compile(r"[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF]")


def read_csv(path: Path) -> list[dict[str, str]]:
    with path.open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def analyze_names(rows: list[dict[str, str]], en_key: str = "name_en", fa_key: str = "name_fa") -> dict:
    total = len(rows)
    fa = sum(1 for r in rows if (r.get(fa_key) or "").strip())
    missing = whitespace = persian = valid = 0
    en_names = []
    suspicious = []
    for r in rows:
        raw = r.get(en_key)
        if raw is None:
            raw = ""
        if raw == "":
            missing += 1
            continue
        if not raw.strip():
            whitespace += 1
            continue
        name = raw.strip()
        en_names.append(name)
        if PERSIAN.search(name):
            persian += 1
            suspicious.append((r.get("id"), r.get(fa_key), name, "persian-in-en"))
            continue
        if len(name) < 2 or name.lower() in {"n/a", "none", "null", "-"}:
            suspicious.append((r.get("id"), r.get(fa_key), name, "short-or-placeholder"))
            continue
        valid += 1
        if name != raw:
            suspicious.append((r.get("id"), r.get(fa_key), name, "outer-spaces"))
    dup = {k: v for k, v in Counter(en_names).items() if v > 1}
    fa_dup = {k: v for k, v in Counter((r.get(fa_key) or "").strip() for r in rows).items() if v > 1}
    incomplete = []
    for r in rows:
        en = (r.get(en_key) or "").strip()
        fa_n = (r.get(fa_key) or "").strip()
        if en and PERSIAN.search(en):
            incomplete.append(r.get("id"))
        elif not en:
            continue
        elif fa_n and PERSIAN.search(fa_n) and en == fa_n:
            incomplete.append(r.get("id"))
    coverage = (valid / total * 100.0) if total else 100.0
    return {
        "total": total,
        "name_fa": fa,
        "valid_en": valid,
        "empty_en": missing,
        "whitespace_en": whitespace,
        "persian_en": persian,
        "dup_en": len(dup),
        "dup_en_names": dup,
        "dup_fa": len(fa_dup),
        "suspicious": suspicious,
        "incomplete": incomplete,
        "needs_review": missing + whitespace + persian + len(suspicious),
        "coverage_pct": round(coverage, 1),
    }


def metro_db_stats() -> dict:
    db = ASSETS / "database" / "metro.db"
    con = sqlite3.connect(str(db))
    con.row_factory = sqlite3.Row
    out = {}
    for table in ("station", "line", "route"):
        rows = [dict(r) for r in con.execute(f"SELECT id, name_fa, name_en FROM {table}")]
        if table == "station":
            grouped = {}
            for r in rows:
                sid = int(r["id"])
                if sid >= 5001:
                    city = "brt"
                elif 4001 <= sid <= 4999:
                    city = "tabriz"
                elif 3001 <= sid <= 3999:
                    city = "shiraz"
                elif 2001 <= sid <= 2999:
                    city = "isfahan"
                elif 1001 <= sid <= 1999:
                    city = "mashhad"
                elif sid in {204, 205, 206, 207, 208, 209, 210}:
                    city = "karaj"
                else:
                    city = "tehran"
                grouped.setdefault(city, []).append(r)
            out["station_by_city"] = {c: analyze_names(rs) for c, rs in grouped.items()}
        out[table] = analyze_names(rows)
    con.close()
    return out


def guide_stats() -> dict:
    attractions = json.loads((ASSETS / "guide" / "attractions.json").read_text(encoding="utf-8"))
    stories = json.loads((ASSETS / "guide" / "stories.json").read_text(encoding="utf-8"))
    places = attractions["places"]
    facilities = attractions.get("facilities", [])
    keys = Counter()
    for p in places:
        keys.update(p.keys())
    cats = Counter(p["c"] for p in places)
    names = Counter(p["n"] for p in places)
    empty_n = sum(1 for p in places if not str(p.get("n") or "").strip())
    empty_d = sum(1 for p in places if not str(p.get("d") or "").strip())
    empty_a = sum(1 for p in places if p.get("a") and not str(p.get("a")).strip())
    has_en = sum(1 for p in places if any(k.endswith("En") or k.endswith("_en") or k in {"n_en", "d_en"} for k in p))
    fac_text = sum(1 for f in facilities if str(f.get("t") or "").strip())
    fac_keys = Counter(f["k"] for f in facilities)
    story_keys = Counter()
    for s in stories["stories"]:
        story_keys.update(s.keys())
    return {
        "attractions": len(places),
        "place_keys": dict(keys),
        "categories": dict(cats),
        "empty_name": empty_n,
        "empty_desc": empty_d,
        "empty_access": empty_a,
        "duplicate_place_names": {k: v for k, v in names.items() if v > 1},
        "places_with_en_fields": has_en,
        "facilities": len(facilities),
        "facility_kinds": dict(fac_keys),
        "facility_with_text": fac_text,
        "stories": len(stories["stories"]),
        "story_keys": dict(story_keys),
        "stories_with_en": sum(
            1
            for s in stories["stories"]
            if any(k.endswith("En") or k.endswith("_en") for k in s)
        ),
    }


def sample_basemap_places(path: Path, limit: int = 12) -> dict:
    data = path.read_bytes()
    # BaseMap.kt: magic/header then layers then placeCount. Read from the end-ish by scanning last 4 bytes of header is fragile.
    # Follow BaseMap.read: skip version int, then layers. Use a conservative approach: search UTF-8 names.
    persian_names = 0
    latin_names = 0
    samples_fa = []
    samples_en = []
    # Walk like BaseMap.read without needing all geometry quality.
    i = 0

    def read_int():
        nonlocal i
        v = struct.unpack_from("<i", data, i)[0]
        i += 4
        return v

    def read_u8():
        nonlocal i
        v = data[i]
        i += 1
        return v

    try:
        _version = read_int()
        layer_count = read_int()
        for _ in range(layer_count):
            _kind = read_u8()
            cell_count = read_int()
            for _c in range(cell_count):
                _cx = read_int()
                _cy = read_int()
                n = read_int()
                i += n * 8  # x,y ints? Map stores two ints per point
        place_count = read_int()
        for _ in range(place_count):
            _kind = read_u8()
            _x = read_int()
            _y = read_int()
            ln = read_u8()
            name = data[i : i + ln].decode("utf-8", "replace")
            i += ln
            if PERSIAN.search(name):
                persian_names += 1
                if len(samples_fa) < limit:
                    samples_fa.append(name)
            elif name.strip():
                latin_names += 1
                if len(samples_en) < limit:
                    samples_en.append(name)
        return {
            "ok": True,
            "places": place_count,
            "persian": persian_names,
            "latin": latin_names,
            "samples_fa": samples_fa,
            "samples_en": samples_en,
            "bytes": path.stat().st_size,
        }
    except Exception as exc:
        return {"ok": False, "error": str(exc), "bytes": path.stat().st_size, "offset": i}


def main() -> None:
    report = {"seed": {}, "metro_db": metro_db_stats(), "guide": guide_stats(), "basemap": {}}
    groups = {
        "tehran": SEED / "stations.csv",
        "karaj": SEED / "karaj" / "stations.csv",
        "mashhad": SEED / "cities" / "mashhad" / "stations.csv",
        "isfahan": SEED / "cities" / "isfahan" / "stations.csv",
        "shiraz": SEED / "cities" / "shiraz" / "stations.csv",
        "tabriz": SEED / "cities" / "tabriz" / "stations.csv",
        "brt": SEED / "brt" / "stations.csv",
    }
    for name, path in groups.items():
        report["seed"][f"stations_{name}"] = analyze_names(read_csv(path))
        report["seed"][f"stations_{name}"]["file"] = str(path.relative_to(ROOT)).replace("\\", "/")
    line_files = {
        "tehran": SEED / "lines.csv",
        "karaj": SEED / "karaj" / "lines.csv",
        "mashhad": SEED / "cities" / "mashhad" / "lines.csv",
        "isfahan": SEED / "cities" / "isfahan" / "lines.csv",
        "shiraz": SEED / "cities" / "shiraz" / "lines.csv",
        "tabriz": SEED / "cities" / "tabriz" / "lines.csv",
        "brt": SEED / "brt" / "lines.csv",
    }
    for name, path in line_files.items():
        if path.exists():
            report["seed"][f"lines_{name}"] = analyze_names(read_csv(path))
    route_files = {
        "tehran": SEED / "routes.csv",
        "karaj": SEED / "karaj" / "routes.csv",
        "mashhad": SEED / "cities" / "mashhad" / "routes.csv",
        "isfahan": SEED / "cities" / "isfahan" / "routes.csv",
        "shiraz": SEED / "cities" / "shiraz" / "routes.csv",
        "tabriz": SEED / "cities" / "tabriz" / "routes.csv",
        "brt": SEED / "brt" / "routes.csv",
    }
    for name, path in route_files.items():
        if path.exists():
            rows = read_csv(path)
            report["seed"][f"routes_{name}"] = analyze_names(rows)
            mixed = [
                {"id": r["id"], "name_en": r.get("name_en", "")}
                for r in rows
                if PERSIAN.search(r.get("name_en") or "")
            ]
            report["seed"][f"routes_{name}"]["persian_route_samples"] = mixed[:8]
    maps = ASSETS / "map"
    for path in sorted(maps.glob("*.bin")):
        if path.name.endswith("_borders.bin") or path.name == "boundaries.bin":
            continue
        report["basemap"][path.name] = sample_basemap_places(path)
    out = Path(__file__).with_name("_plan_inventory.json")
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(out)


if __name__ == "__main__":
    main()
