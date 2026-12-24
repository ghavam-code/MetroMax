"""Write a semantic inventory of guide and story English fields.

The CSVs are QA artefacts, not a source of translations. Does not invent replacements.
"""
from __future__ import annotations

import csv
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
GUIDE = ROOT / "android/app/src/main/assets/guide/attractions.json"
STORIES = ROOT / "android/app/src/main/assets/guide/stories.json"
OUT = ROOT / "work/debug9-english-final/statistics"
PERSIAN = re.compile(r"[\u0600-\u06FF]")


def classification(source: str, english: str) -> tuple[str, str]:
    src = (source or "").strip()
    en = (english or "").strip()
    if not src:
        return "no_source", "Persian source is empty."
    if not en:
        return "missing", "English is empty."
    if PERSIAN.search(en):
        return "persian", "English still contains Persian letters."
    return "reviewed", "English present."


def write(path: Path, fields: list[str], rows: list[dict]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)


def main() -> None:
    guide = json.loads(GUIDE.read_text(encoding="utf-8"))
    places = []
    for row in guide.get("places", []):
        klass, note = classification(row.get("n", ""), row.get("nEn", ""))
        places.append({
            "station": row.get("s", ""),
            "name_fa": row.get("n", ""),
            "name_en": row.get("nEn", ""),
            "desc_fa": row.get("d", ""),
            "desc_en": row.get("dEn", ""),
            "classification": klass,
            "note": note,
        })
    facilities = []
    for row in guide.get("facilities", []):
        klass, note = classification(row.get("t", ""), row.get("tEn", ""))
        facilities.append({
            "station": row.get("s", ""),
            "kind": row.get("k", row.get("kind", "")),
            "text_fa": row.get("t", ""),
            "text_en": row.get("tEn", ""),
            "classification": klass,
            "note": note,
        })
    stories = []
    data = json.loads(STORIES.read_text(encoding="utf-8"))
    for row in data.get("stories", []):
        has_fa = bool((row.get("story") or "").strip())
        has_en = bool((row.get("storyEn") or "").strip())
        if has_fa and has_en and not PERSIAN.search(row.get("storyEn", "")):
            klass, note = "reviewed", "History present in both languages."
        elif not has_fa and not has_en:
            klass, note = "no_source", "No Persian story; empty English is valid."
        else:
            klass, note = classification(row.get("story", ""), row.get("storyEn", ""))
        stories.append({
            "station": row.get("s", ""),
            "name_fa": row.get("n", ""),
            "name_en": row.get("nEn", ""),
            "has_story_fa": has_fa,
            "has_story_en": has_en,
            "classification": klass,
            "note": note,
        })
    write(OUT / "attraction-english-audit.csv",
          ["station", "name_fa", "name_en", "desc_fa", "desc_en", "classification", "note"], places)
    write(OUT / "facility-english-audit.csv",
          ["station", "kind", "text_fa", "text_en", "classification", "note"], facilities)
    write(OUT / "story-english-audit.csv",
          ["station", "name_fa", "name_en", "has_story_fa", "has_story_en", "classification", "note"],
          stories)
    print("places", len(places), "facilities", len(facilities), "stories", len(stories))
    for label, rows in (("places", places), ("facilities", facilities), ("stories", stories)):
        counts: dict[str, int] = {}
        for row in rows:
            counts[row["classification"]] = counts.get(row["classification"], 0) + 1
        print(label, counts)


if __name__ == "__main__":
    main()
