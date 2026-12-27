"""Write the app's physical-to-logical BRT map from the confirmed source_map. Idempotent.

Logical ids are flattened to the root of the chain, matching the guide's brtLogical map.
"""
import csv
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "data/seed/brt/source_map.csv"
OUT = ROOT / "android/app/src/main/assets/database/brt_platforms.csv"


def root(raw: dict[int, int], sid: int) -> int:
    seen = set()
    current = sid
    while current in raw and raw[current] != current and current not in seen:
        seen.add(current)
        current = raw[current]
    return current


def main():
    raw = {}
    with SRC.open(encoding="utf-8-sig", newline="") as fh:
        for row in csv.DictReader(fh):
            raw[int(row["station_id"])] = int(row["logical_id"])
    rows = sorted((sid, root(raw, sid)) for sid in raw)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with OUT.open("w", encoding="utf-8", newline="") as fh:
        writer = csv.writer(fh)
        writer.writerow(["platform_id", "logical_id"])
        writer.writerows(rows)
    print("platforms", len(rows), "logical", len({logical for _, logical in rows}))


if __name__ == "__main__":
    main()
