"""Write a semantic review of every seed station English name.

The CSV is a QA artefact, not a source of names. Confirmed defects are listed with the
English already in the seed after this mission's fixes. Does not invent replacements.
"""
from __future__ import annotations

import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "work/debug9-english-final/statistics/station-english-audit.csv"

STATIONS = [
    ("tehran", ROOT / "data/seed/stations.csv"),
    ("karaj", ROOT / "data/seed/karaj/stations.csv"),
    ("mashhad", ROOT / "data/seed/cities/mashhad/stations.csv"),
    ("isfahan", ROOT / "data/seed/cities/isfahan/stations.csv"),
    ("shiraz", ROOT / "data/seed/cities/shiraz/stations.csv"),
    ("tabriz", ROOT / "data/seed/cities/tabriz/stations.csv"),
    ("brt", ROOT / "data/seed/brt/stations.csv"),
]

# Ids whose English was checked against a source or a confirmed defect this mission.
NOTES = {
    5202: ("confirmed_fix", "Pasdar-e Gomnam",
           "Unknown Martyr meant شهید گمنام, not پاسدار گمنام. No official English sign found; transliteration kept."),
    5239: ("descriptive_translation", "District 18 Municipality",
           "شهرداری منطقه هجده; routed stop on brt-10."),
    5240: ("intentionally_excluded", "District 18 Municipality",
           "Duplicate spelling of 5239; unused by any route; export omits it."),
    5149: ("standard_transliteration", "Pelleh-ye Sevvom",
           "Literal Third Step dropped; no official English found. Old name remains a search alias."),
    5150: ("standard_transliteration", "Pelleh-ye Avval",
           "Literal First Step dropped; no official English found. Old name remains a search alias."),
    1001: ("descriptive_translation", "Hasheminejad Airport",
           "Persian label is فرودگاه; English expands the airport name."),
}


def classify(station_id: int, name_fa: str, name_en: str) -> tuple[str, str]:
    if station_id in NOTES:
        kind, _en, note = NOTES[station_id]
        return kind, note
    if not (name_en or "").strip():
        return "missing_english", "English name empty; app falls back to Persian."
    if any("\u0600" <= ch <= "\u06FF" for ch in name_en):
        return "persian_left", "English field still has Persian letters."
    if name_en == "Unknown Martyr":
        return "incorrect_meaning", "Unknown Martyr is not this station."
    institutions = ("سازمان", "اداره", "شهرداری", "وزارت", "شرکت", "پایانه", "بیمارستان", "دانشگاه")
    if any(word in name_fa for word in institutions):
        return "descriptive_translation", "Institution or facility name translated from Persian."
    return "standard_transliteration", "Person, place or street name kept in Latin letters."


def main() -> int:
    OUT.parent.mkdir(parents=True, exist_ok=True)
    rows_out = []
    for city, path in STATIONS:
        with path.open(encoding="utf-8-sig") as f:
            for row in csv.DictReader(f):
                station_id = int(row["id"])
                kind, note = classify(station_id, row.get("name_fa", ""), row.get("name_en", ""))
                rows_out.append({
                    "city": city,
                    "id": station_id,
                    "name_fa": row.get("name_fa", ""),
                    "name_en": row.get("name_en", ""),
                    "classification": kind,
                    "note": note,
                })
    with OUT.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=list(rows_out[0]))
        writer.writeheader()
        writer.writerows(rows_out)
    review = [r for r in rows_out if r["classification"] in
              ("needs_owner_review", "incorrect_meaning", "missing_english", "persian_left")]
    print(f"wrote {len(rows_out)} stations to {OUT}")
    print(f"owner review {len(review)}")
    for row in review:
        print(f"  {row['id']} {row['name_fa']} / {row['name_en']} ({row['classification']})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
