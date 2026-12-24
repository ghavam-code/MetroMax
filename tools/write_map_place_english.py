"""Write data/seed/map_place_english.csv from the packed maps and the reviewed name table.

Existing Latin labels already packed in the maps are kept. Missing labels take the
reviewed name, then a numbered Zone/District pattern. The script does not rebuild roads.
"""
from __future__ import annotations

import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))

from metro_tools import basemap
from metro_tools.place_english import FIELDS, TABLE, pattern_english
from metro_tools.place_english_names import NAMES

CITIES = ("tehran", "mashhad", "isfahan", "shiraz", "tabriz")
ASSETS = ROOT / "android/app/src/main/assets/map"


def main() -> int:
    rows = []
    missing = []
    for city in CITIES:
        for kind, x, y, name, existing in basemap.unpack_places(ASSETS / f"{city}.bin"):
            if (existing or "").strip():
                rows.append({
                    "city": city, "kind": kind, "x": x, "y": y, "name_fa": name,
                    "name_en": existing.strip(), "source": "existing_latin",
                    "note": "Already packed before this table.",
                })
                continue
            reviewed = NAMES.get((city, name))
            patterned = pattern_english(name, city)
            if reviewed:
                english, source = reviewed
                note = "Reviewed for the packed map."
            elif patterned:
                english, source = patterned
                note = "Numbered zone or district already used on the same map."
            else:
                missing.append((city, kind, x, y, name))
                continue
            rows.append({
                "city": city, "kind": kind, "x": x, "y": y, "name_fa": name,
                "name_en": english, "source": source, "note": note,
            })
    TABLE.parent.mkdir(parents=True, exist_ok=True)
    with TABLE.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=FIELDS)
        writer.writeheader()
        writer.writerows(rows)
    print(f"wrote {len(rows)} rows to {TABLE}")
    if missing:
        print(f"{len(missing)} labels still have no English:")
        for item in missing:
            print(" ", item)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
