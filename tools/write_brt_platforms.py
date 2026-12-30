"""Write the app's physical-to-logical BRT map from the confirmed source_map. Idempotent.

Logical ids are flattened to the root of the chain, matching the guide's brtLogical map.
"""
import csv
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "data/seed/brt/source_map.csv"
OUT = ROOT / "android/app/src/main/assets/database/brt_platforms.csv"


def main(output=OUT):
    from metro_tools.brt.approved import groups
    rows = sorted(groups(SRC).items())
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open("w", encoding="utf-8", newline="") as fh:
        writer = csv.writer(fh)
        writer.writerow(["platform_id", "logical_id"])
        writer.writerows(rows)
    print("platforms", len(rows), "logical", len({logical for _, logical in rows}))


if __name__ == "__main__":
    main()
