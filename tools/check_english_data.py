"""Check that shipped English names and guide fields are present and contain no Persian letters.

Reads seed CSVs and the bundled guide JSON. Does not touch rides, secrets or the master database.
Exit 1 when a required English field is empty or still Persian.
"""
from __future__ import annotations

import csv
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PERSIAN = re.compile(r"[\u0600-\u06FF]")
STATIONS = [
    ROOT / "data/seed/stations.csv",
    ROOT / "data/seed/karaj/stations.csv",
    ROOT / "data/seed/cities/mashhad/stations.csv",
    ROOT / "data/seed/cities/isfahan/stations.csv",
    ROOT / "data/seed/cities/shiraz/stations.csv",
    ROOT / "data/seed/cities/tabriz/stations.csv",
    ROOT / "data/seed/brt/stations.csv",
]
ROUTES = [
    ROOT / "data/seed/routes.csv",
    ROOT / "data/seed/karaj/routes.csv",
    ROOT / "data/seed/cities/mashhad/routes.csv",
    ROOT / "data/seed/cities/isfahan/routes.csv",
    ROOT / "data/seed/cities/shiraz/routes.csv",
    ROOT / "data/seed/cities/tabriz/routes.csv",
    ROOT / "data/seed/brt/routes.csv",
]
GUIDE = ROOT / "android/app/src/main/assets/guide/attractions.json"
STORIES = ROOT / "android/app/src/main/assets/guide/stories.json"
ALIASES = ROOT / "data/seed/station_search_aliases.csv"
ASSET_ALIASES = ROOT / "android/app/src/main/assets/station_search_aliases.csv"


def rows(path: Path) -> list[dict]:
    with path.open(encoding="utf-8-sig") as f:
        return list(csv.DictReader(f))


def bad_en(text: str) -> bool:
    value = (text or "").strip()
    return not value or bool(PERSIAN.search(value))


def main() -> int:
    problems: list[str] = []
    for path in STATIONS:
        for row in rows(path):
            if bad_en(row.get("name_en", "")):
                problems.append(f"{path.name} station {row.get('id')} English name")
    for path in ROUTES:
        for row in rows(path):
            if bad_en(row.get("name_en", "")):
                problems.append(f"{path} route {row.get('id')} English name")
    guide = json.loads(GUIDE.read_text(encoding="utf-8"))
    for place in guide["places"]:
        if bad_en(place.get("nEn", "")):
            problems.append(f"place {place.get('n')} English name")
        if (place.get("d") or "").strip() and bad_en(place.get("dEn", "")):
            problems.append(f"place {place.get('n')} English description")
        if (place.get("a") or "").strip() and bad_en(place.get("aEn", "")):
            problems.append(f"place {place.get('n')} English access")
        if (place.get("h") or "").strip() and bad_en(place.get("hEn", "")):
            problems.append(f"place {place.get('n')} English hours")
    for facility in guide.get("facilities", []):
        if (facility.get("t") or "").strip() and bad_en(facility.get("tEn", "")):
            problems.append(f"facility {facility.get('s')} English location")
    stories = json.loads(STORIES.read_text(encoding="utf-8"))
    for story in stories["stories"]:
        if bad_en(story.get("nEn", "")) or bad_en(story.get("whereEn", "")):
            problems.append(f"story {story.get('s')} English name or surroundings")
        if (story.get("story") or "").strip() and bad_en(story.get("storyEn", "")):
            problems.append(f"story {story.get('s')} English history")
    ids = set()
    for path in STATIONS:
        for row in rows(path):
            ids.add(row.get("id"))
    for path in (ALIASES, ASSET_ALIASES):
        if not path.exists():
            problems.append(f"missing {path.name}")
            continue
        for row in rows(path):
            if row.get("id") not in ids:
                problems.append(f"alias {row.get('id')} is not a seed station")
            if bad_en(row.get("alias", "")):
                problems.append(f"alias {row.get('id')} empty or Persian")
    if ALIASES.exists() and ASSET_ALIASES.exists() and ALIASES.read_text(encoding="utf-8") != ASSET_ALIASES.read_text(encoding="utf-8"):
        problems.append("bundled search aliases differ from the seed table")
    if problems:
        print("\n".join(problems[:50]))
        print(f"{len(problems)} problems")
        return 1
    print("english data ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
