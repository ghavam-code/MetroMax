import csv
from collections import Counter
from pathlib import Path

root = Path(__file__).resolve().parent / "statistics"
for name in (
    "station-english-audit.csv",
    "attraction-english-audit.csv",
    "facility-english-audit.csv",
    "story-english-audit.csv",
):
    path = root / name
    if not path.is_file():
        print(name, "MISSING")
        continue
    with path.open(encoding="utf-8-sig", newline="") as f:
        rows = list(csv.DictReader(f))
    print(name, "rows", len(rows), "cols", rows[0].keys() if rows else [])
    for key in rows[0]:
        if "review" in key.lower() or "status" in key.lower() or "problem" in key.lower() or key in {"note", "flag"}:
            print(" ", key, Counter(r.get(key, "") for r in rows).most_common(8))
