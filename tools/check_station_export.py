"""Classify every seed station against the app export filter.

The bundled metro.db keeps metro/city stations and only those BRT stops a route still uses
(`id < 5001 OR id IN route_stop`). Unused BRT ids stay in the seed with their English name;
they are not missing translations. This tool reports that classification. It does not change
the export filter.

Exit 1 when a station that should be exported is missing, or an unused BRT stop was exported.
"""
from __future__ import annotations

import csv
import sqlite3
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SEED_STATIONS = [
    ROOT / "data/seed/stations.csv",
    ROOT / "data/seed/karaj/stations.csv",
    ROOT / "data/seed/cities/mashhad/stations.csv",
    ROOT / "data/seed/cities/isfahan/stations.csv",
    ROOT / "data/seed/cities/shiraz/stations.csv",
    ROOT / "data/seed/cities/tabriz/stations.csv",
    ROOT / "data/seed/brt/stations.csv",
]
ROUTE_STOPS = [
    ROOT / "data/seed/route_stops.csv",
    ROOT / "data/seed/karaj/route_stops.csv",
    ROOT / "data/seed/cities/mashhad/route_stops.csv",
    ROOT / "data/seed/cities/isfahan/route_stops.csv",
    ROOT / "data/seed/cities/shiraz/route_stops.csv",
    ROOT / "data/seed/cities/tabriz/route_stops.csv",
    ROOT / "data/seed/brt/route_stops.csv",
]
APP_DB = ROOT / "android/app/src/main/assets/database/metro.db"
BRT_MIN_ID = 5001


def rows(path: Path) -> list[dict]:
    with path.open(encoding="utf-8-sig") as f:
        return list(csv.DictReader(f))


def seed_stations(paths: list[Path] | None = None) -> dict[int, dict]:
    out: dict[int, dict] = {}
    for path in paths or SEED_STATIONS:
        if not path.exists():
            continue
        for row in rows(path):
            out[int(row["id"])] = row
    return out


def used_ids(paths: list[Path] | None = None) -> set[int]:
    ids: set[int] = set()
    for path in paths or ROUTE_STOPS:
        if not path.exists():
            continue
        for row in rows(path):
            ids.add(int(row["station_id"]))
    return ids


def should_export(station_id: int, used: set[int]) -> bool:
    return station_id < BRT_MIN_ID or station_id in used


def classify(station_id: int, used: set[int], exported: set[int] | None) -> str:
    expected = should_export(station_id, used)
    if exported is None:
        return "exported" if expected else "intentionally_excluded"
    present = station_id in exported
    if expected and present:
        return "exported"
    if expected and not present:
        return "missing_from_export"
    if not expected and present:
        return "unexpected_in_export"
    return "intentionally_excluded"


def exported_ids(db: Path = APP_DB) -> set[int]:
    conn = sqlite3.connect(db.as_uri() + "?mode=ro", uri=True)
    try:
        return {int(r[0]) for r in conn.execute("SELECT id FROM station")}
    finally:
        conn.close()


def report(stations: dict[int, dict], used: set[int], exported: set[int] | None) -> list[dict]:
    rows_out = []
    for station_id, row in sorted(stations.items()):
        kind = classify(station_id, used, exported)
        rows_out.append({
            "id": station_id,
            "name_fa": row.get("name_fa", ""),
            "name_en": row.get("name_en", ""),
            "on_route": station_id in used,
            "classification": kind,
        })
    return rows_out


def main() -> int:
    stations = seed_stations()
    used = used_ids()
    exported = exported_ids() if APP_DB.exists() else None
    items = report(stations, used, exported)
    problems = [r for r in items if r["classification"] in ("missing_from_export", "unexpected_in_export")]
    excluded = [r for r in items if r["classification"] == "intentionally_excluded"]
    print(f"seed {len(items)}, exported {0 if exported is None else len(exported)}, "
          f"intentionally excluded {len(excluded)}")
    for row in excluded:
        print(f"excluded {row['id']} {row['name_fa']} / {row['name_en']}")
    if problems:
        for row in problems:
            print(f"{row['classification']} {row['id']} {row['name_fa']}")
        return 1
    print("station export ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
