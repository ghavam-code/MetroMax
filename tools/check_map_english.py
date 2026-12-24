"""Check packed city-map English labels against the durable mapping table.

Roads and Persian names stay in the same MBM1 file. An empty or Persian English
label fails. Exit 1 on any gap. Does not rebuild maps or touch rides.
"""
from __future__ import annotations

import csv
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))

from metro_tools.basemap import unpack_places  # noqa: E402
from metro_tools.place_english import TABLE, load_table  # noqa: E402

MAPS = ROOT / "android/app/src/main/assets/map"
CITIES = ("tehran", "mashhad", "isfahan", "shiraz", "tabriz")
PERSIAN = re.compile(r"[\u0600-\u06FF]")


def table_rows() -> list[dict]:
    with TABLE.open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def main() -> int:
    problems: list[str] = []
    table = load_table()
    packed = 0
    filled = 0
    packed_keys = set()
    for city in CITIES:
        path = MAPS / f"{city}.bin"
        places = unpack_places(path)
        packed += len(places)
        for kind, x, y, name, name_en in places:
            key = (city, kind, x, y, name)
            packed_keys.add(key)
            row = table.get(key)
            if row is None:
                problems.append(f"{city} {name} missing from {TABLE.name}")
                continue
            expected = (row.get("name_en") or "").strip()
            if expected != (name_en or "").strip():
                problems.append(f"{city} {name}: packed {name_en!r} != table {expected!r}")
            if not (name_en or "").strip() or PERSIAN.search(name_en or ""):
                problems.append(f"{city} {name}: English empty or Persian")
            else:
                filled += 1
    extra = [row for row in table_rows() if (row["city"], int(row["kind"]), int(row["x"]), int(row["y"]), row["name_fa"]) not in packed_keys]
    # A leftover table row is a problem: the key no longer matches a packed place.
    for row in extra:
        problems.append(f"table leftover {row['city']} {row['name_fa']}")
    print(f"map english {filled}/{packed}")
    if problems:
        print("\n".join(problems[:40]))
        print(f"{len(problems)} problems")
        return 1
    print("map english ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
