"""Map retired BRT station ids onto the current directional network.

  python tools/brt_legacy_map.py [--write]

A unique logical station is used. If the old stop split into two unconfirmed
platforms, the old id is left unmapped so the app can ask again instead of guessing.
"""
from __future__ import annotations

import csv
from collections import defaultdict
from pathlib import Path

from poi_assign import haversine_m
from poi_extract import normalize_name

REPO = Path(__file__).resolve().parents[1]
OLD = REPO / "data/seed/brt/legacy/stations.csv"
NEW = REPO / "data/seed/brt/stations.csv"
SOURCE = REPO / "data/seed/brt/source_map.csv"
STOPS = REPO / "data/seed/brt/route_stops.csv"
OLD_STOPS = REPO / "data/seed/brt/legacy/route_stops.csv"
OLD_ROUTES = REPO / "data/seed/brt/legacy/routes.csv"
OUT = REPO / "android/app/src/main/assets/database/brt_legacy_ids.csv"
QA = REPO / "work/poi-brt-final-qa/07-migration"


def rows(path: Path) -> list[dict]:
    with path.open(encoding="utf-8-sig", newline="") as fh:
        return list(csv.DictReader(fh))


def root_map() -> dict[int, int]:
    raw = {int(r["station_id"]): int(r["logical_id"]) for r in rows(SOURCE)}

    def root(sid: int) -> int:
        seen = set()
        cur = sid
        while cur in raw and raw[cur] != cur and cur not in seen:
            seen.add(cur)
            cur = raw[cur]
        return cur

    return {sid: root(sid) for sid in raw}


def build() -> list[dict]:
    logical = root_map()
    new_by_name = defaultdict(list)
    new_points = {}
    for row in rows(NEW):
        nid = int(row["id"])
        new_by_name[normalize_name(row["name_fa"])].append(nid)
        # Direction suffixes such as «س» are not part of the old stop name.
        stripped = normalize_name(row["name_fa"].rstrip(" س"))
        if stripped:
            new_by_name[stripped].append(nid)
        if row.get("lat") and row.get("lon"):
            new_points[nid] = (float(row["lat"]), float(row["lon"]))
    old_lines = defaultdict(set)
    route_line = {r["id"]: r["line_id"] for r in rows(OLD_ROUTES)}
    for row in rows(OLD_STOPS):
        old_lines[int(row["station_id"])].add(route_line.get(row["route_id"], ""))
    new_lines = defaultdict(set)
    for row in rows(STOPS):
        new_lines[int(row["station_id"])].add(row["route_id"].split(":")[0])

    out = []
    for row in rows(OLD):
        oid = int(row["id"])
        matches = []
        for nid in dict.fromkeys(new_by_name.get(normalize_name(row["name_fa"]), [])):
            if old_lines[oid] and new_lines[nid] and old_lines[oid].isdisjoint(new_lines[nid]):
                continue
            matches.append(nid)
        if not matches and row.get("lat") and row.get("lon"):
            lat, lon = float(row["lat"]), float(row["lon"])
            near = [
                nid for nid, (y, x) in new_points.items()
                if haversine_m(lat, lon, y, x) <= 80
                and not (old_lines[oid] and new_lines[nid] and old_lines[oid].isdisjoint(new_lines[nid]))
            ]
            matches = near
        logicals = sorted({logical.get(i, i) for i in matches})
        if len(logicals) == 1:
            status = "logical"
            target = logicals[0]
        elif not matches:
            status = "unmatched"
            target = ""
        else:
            status = "ambiguous"
            target = ""
        out.append({
            "old_id": oid,
            "old_name": row["name_fa"],
            "new_id": target,
            "status": status,
            "candidates": "|".join(str(i) for i in logicals),
        })
    return out


def write(mapped: list[dict]) -> None:
    QA.mkdir(parents=True, exist_ok=True)
    fields = ["old_id", "old_name", "new_id", "status", "candidates"]
    for path in (OUT, QA / "brt_legacy_ids.csv"):
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open("w", encoding="utf-8-sig", newline="") as fh:
            w = csv.DictWriter(fh, fieldnames=fields)
            w.writeheader()
            w.writerows(mapped)
    unique = sum(1 for r in mapped if r["status"] == "logical")
    amb = sum(1 for r in mapped if r["status"] == "ambiguous")
    none = sum(1 for r in mapped if r["status"] == "unmatched")
    (QA / "MIGRATION_MAP.md").write_text(
        f"# نگاشت شناسه قدیمی BRT\n\nقطعی منطقی: {unique}\nمبهم: {amb}\nبدون تطبیق: {none}\n",
        encoding="utf-8",
    )
    print(f"legacy {len(mapped)} logical={unique} ambiguous={amb} unmatched={none}")


def main() -> None:
    import argparse
    parser = argparse.ArgumentParser()
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    mapped = build()
    if args.write:
        write(mapped)
    else:
        unique = sum(1 for r in mapped if r["status"] == "logical")
        print(f"legacy {len(mapped)} logical={unique}")


if __name__ == "__main__":
    main()
