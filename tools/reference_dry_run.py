"""Local reference dry-run. Reads the exported metro.db and prints what a publish would send.

Does not sign, upload, or open a network connection. Never pass --yes here.
"""
from __future__ import annotations

import gzip
import hashlib
import json
import sqlite3
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "android/app/src/main/assets/database"
TABLES = (
    "line", "station", "route", "route_stop", "cell_station", "neighbor_station", "meta",
    "track_bend", "tt_pattern", "tt_pattern_stop", "tt_trip", "line_time", "geo_track",
)


def main() -> int:
    db_path = ASSETS / "metro.db"
    meta = json.loads((ASSETS / "metro.meta.json").read_text(encoding="utf-8"))
    with sqlite3.connect(db_path.as_uri() + "?mode=ro", uri=True) as source:
        tables = {}
        for table in TABLES:
            result = source.execute(f'SELECT * FROM "{table}"')
            tables[table] = {"columns": [c[0] for c in result.description], "rows": result.fetchall()}
        stations = {row[0]: row for row in source.execute("SELECT id, name_fa, name_en FROM station")}
    payload = gzip.compress(json.dumps(tables, ensure_ascii=False, separators=(",", ":")).encode(), mtime=0)
    digest = hashlib.sha256(payload).hexdigest()
    print(f"data_version {meta['data_version']}")
    print(f"schema_version {meta['schema_version']}")
    print(f"stations {len(stations)} gzip_bytes {len(payload)} sha256 {digest}")
    print("5149", stations.get(5149))
    print("5150", stations.get(5150))
    print("5202", stations.get(5202))
    print("5239", stations.get(5239))
    print("5240", stations.get(5240))
    if 5240 in stations:
        print("5240 should stay out of the export")
        return 1
    if not stations.get(5149) or stations[5149][2] != "Pelleh-ye Sevvom":
        print("5149 English name missing from export")
        return 1
    print("local dry-run ok; nothing was published")
    return 0


if __name__ == "__main__":
    sys.exit(main())
