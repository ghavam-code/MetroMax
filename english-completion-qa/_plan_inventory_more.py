"""Extra plan inventory: Tehran names, BRT duplicate Persian names, guide sizes."""
from __future__ import annotations

import csv
import json
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PERSIAN = re.compile(r"[\u0600-\u06FF]")


def rows(path: Path):
    with path.open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def main() -> None:
    tehran = rows(ROOT / "data/seed/stations.csv")
    print("TEHRAN")
    for r in tehran:
        en = r["name_en"]
        flags = []
        if "  " in en:
            flags.append("double-space")
        if re.search(r"-\s", en) or re.search(r"\s-", en):
            flags.append("hyphen-space")
        if "Emam" in en or "emam" in en:
            flags.append("Emam")
        if "-e " in en or en.endswith("-e"):
            flags.append("ezafe")
        if "(" in en:
            flags.append("paren")
        print(f"{r['id']}\t{r['name_fa']}\t{en}\t{','.join(flags)}")
    brt = rows(ROOT / "data/seed/brt/stations.csv")
    dups = {k: v for k, v in Counter(r["name_fa"] for r in brt).items() if v > 1}
    print("BRT_DUP_FA")
    for name, count in sorted(dups.items(), key=lambda x: (-x[1], x[0])):
        ids = [r["id"] for r in brt if r["name_fa"] == name]
        print(count, name, ids)
    fac = rows(ROOT / "data/seed/station_facilities.csv")
    print("FAC_CSV", len(fac), Counter(r["kind"] for r in fac), "text", sum(1 for r in fac if r["text"].strip()))
    g = json.loads((ROOT / "android/app/src/main/assets/guide/attractions.json").read_text(encoding="utf-8"))
    print("GUIDE_JSON_BYTES", (ROOT / "android/app/src/main/assets/guide/attractions.json").stat().st_size)
    print("STORIES_BYTES", (ROOT / "android/app/src/main/assets/guide/stories.json").stat().st_size)
    print("METRO_DB_BYTES", (ROOT / "android/app/src/main/assets/database/metro.db").stat().st_size)
    print("HOURS", sum(1 for p in g["places"] if p.get("h")))
    print("ACCESS", sum(1 for p in g["places"] if p.get("a")))
    print("DESC", sum(1 for p in g["places"] if p.get("d")))
    print("UNIQUE_PLACE_NAMES", len({p["n"] for p in g["places"]}))
    print("STATIONS_WITH_PLACES", len({p["s"] for p in g["places"]}))
    stories = json.loads((ROOT / "android/app/src/main/assets/guide/stories.json").read_text(encoding="utf-8"))
    print("STORIES", len(stories["stories"]))
    print("PLACE_KEYS", sorted({k for p in g["places"] for k in p}))
    print("STORY_KEYS", sorted({k for s in stories["stories"] for k in s}))
    print("CATS", dict(Counter(p["c"] for p in g["places"])))


if __name__ == "__main__":
    main()
