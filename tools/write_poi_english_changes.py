"""Write POI-English-Changes.xlsx from the current guide versus reviewed names."""
import json
from pathlib import Path

from openpyxl import Workbook

ROOT = Path(__file__).resolve().parents[1]
GUIDE = ROOT / "android/app/src/main/assets/guide/attractions.json"
BEFORE = ROOT / "work/online-db-final-qa/poi_en_before.json"
OUTS = [
    ROOT / "work/online-db-final-qa/POI-English-Changes.xlsx",
    ROOT / "docs/online-db-final/POI-English-Changes.xlsx",
]


def main():
    data = json.loads(GUIDE.read_text(encoding="utf-8"))
    before = json.loads(BEFORE.read_text(encoding="utf-8")) if BEFORE.exists() else {}
    rows = []
    seen = set()
    for place in data["places"]:
        if str(place.get("src")) != "z":
            continue
        key = place["n"]
        if key in seen:
            continue
        seen.add(key)
        old = before.get(key, "")
        new = place.get("nEn", "")
        rows.append((place["n"], old, new, "بله" if old != new else "خیر", place.get("poi")))
    book = Workbook()
    sheet = book.active
    sheet.title = "تغییرات"
    sheet.append(["نام فارسی", "انگلیسی قبلی", "انگلیسی جدید", "تغییر کرد", "شناسه منبع"])
    for row in sorted(rows):
        sheet.append(list(row))
    changed = sum(1 for row in rows if row[3] == "بله")
    for path in OUTS:
        path.parent.mkdir(parents=True, exist_ok=True)
        book.save(path)
        print(path, "rows", len(rows), "changed", changed)


if __name__ == "__main__":
    main()
