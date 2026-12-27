"""Idempotent import of the current catalog into private mm_ops. Default is local only.

    python tools/publish/import_ops.py --dsn postgresql://...
    python tools/publish/with_password.py import_ops.py --live
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
from reference_catalog import FIELDS, collect, sha  # noqa: E402


def connect_dsn(dsn: str):
    import psycopg
    from restore_mm_reference import refuse_remote

    refuse_remote(dsn)
    return psycopg.connect(dsn)


def connect_live():
    from online_db import connect

    return connect()


def rows_of(parts, name):
    table = json.loads(parts["network/" + name])
    cols = table["columns"]
    return [dict(zip(cols, row)) for row in table["rows"]]


def csv_rows(payload: bytes):
    text = payload.decode("utf-8")
    return list(csv.DictReader(io.StringIO(text)))


def upsert_network(cur, parts) -> None:
    for name, fields in FIELDS.items():
        cols = fields.split(",")
        records = rows_of(parts, name)
        placeholders = ",".join(["%s"] * len(cols))
        conflict = {
            "line": "id",
            "station": "id",
            "route": "id",
            "route_stop": "route_id, seq",
            "cell_station": "mcc, mnc, rat, cid, station_id",
            "neighbor_station": "mcc, mnc, rat, arfcn, pci, station_id",
            "meta": "key",
            "track_bend": "line_id, station_a, station_b, seq",
            "tt_pattern": "id",
            "tt_pattern_stop": "pattern_id, seq",
            "tt_trip": "pattern_id, trip_no",
            "line_time": "line_id",
            "geo_track": "line_id, station_a, station_b, seq",
        }[name]
        updates = ",".join(f"{c}=EXCLUDED.{c}" for c in cols if c not in conflict.replace(" ", "").split(","))
        sql = (
            f"INSERT INTO mm_ops.{name} ({fields}) VALUES ({placeholders}) "
            f"ON CONFLICT ({conflict}) DO UPDATE SET {updates}"
            if updates
            else f"INSERT INTO mm_ops.{name} ({fields}) VALUES ({placeholders}) ON CONFLICT ({conflict}) DO NOTHING"
        )
        values = []
        for rec in records:
            row = []
            for col in cols:
                value = rec[col]
                if col == "p" and value is not None:
                    value = json.dumps(value)
                row.append(value)
            values.append(tuple(row))
        cur.executemany(sql, values)


def import_all(cur, version, parts) -> dict:
    apply_schema_safe(cur)
    upsert_network(cur, parts)
    platforms = csv_rows(parts["asset/database/brt_platforms.csv"])
    cur.executemany(
        """INSERT INTO mm_ops.brt_platform(platform_id, logical_id) VALUES (%s,%s)
           ON CONFLICT (platform_id) DO UPDATE SET logical_id=EXCLUDED.logical_id""",
        [(int(r["platform_id"]), int(r["logical_id"])) for r in platforms],
    )
    legacy = csv_rows(parts["asset/database/brt_legacy_ids.csv"])
    if legacy:
        keys = list(legacy[0])
        cur.executemany(
            """INSERT INTO mm_ops.brt_legacy(old_id, old_name, new_id, status, candidates)
               VALUES (%s,%s,%s,%s,%s)
               ON CONFLICT (old_id) DO UPDATE SET old_name=EXCLUDED.old_name, new_id=EXCLUDED.new_id,
                 status=EXCLUDED.status, candidates=EXCLUDED.candidates""",
            [
                (
                    int(r["old_id"]),
                    r.get("old_name"),
                    int(r["new_id"]) if r.get("new_id") else None,
                    r.get("status"),
                    r.get("candidates"),
                )
                for r in legacy
            ],
        )
    transfers = csv_rows(parts["asset/database/brt_transfers.csv"])
    cur.executemany(
        """INSERT INTO mm_ops.transfer(metro_id, platform_id, line_id, direction, walk_m, walk_s, enter, exit, valid, note)
           VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
           ON CONFLICT (metro_id, platform_id, line_id, direction) DO UPDATE SET
             walk_m=EXCLUDED.walk_m, walk_s=EXCLUDED.walk_s, enter=EXCLUDED.enter,
             exit=EXCLUDED.exit, valid=EXCLUDED.valid, note=EXCLUDED.note""",
        [
            (
                int(r["metro_id"]), int(r["platform_id"]), r["line_id"], r["direction"],
                float(r["walk_m"]), int(r["walk_s"]), int(r["enter"]), int(r["exit"]),
                int(r["valid"]), r.get("note"),
            )
            for r in transfers
        ],
    )
    aliases = csv_rows(parts["asset/station_search_aliases.csv"])
    if aliases:
        alias_cols = list(aliases[0])
        cur.executemany(
            """INSERT INTO mm_ops.search_alias(station_id, alias) VALUES (%s,%s)
               ON CONFLICT DO NOTHING""",
            [(int(r[alias_cols[0]]), r[alias_cols[1]]) for r in aliases],
        )
    cur.executemany(
        """INSERT INTO mm_ops.poi_source(id, name, category, type, latitude, longitude)
           VALUES (%s,%s,%s,%s,%s,%s)
           ON CONFLICT (id) DO UPDATE SET name=EXCLUDED.name, category=EXCLUDED.category,
             type=EXCLUDED.type, latitude=EXCLUDED.latitude, longitude=EXCLUDED.longitude""",
        [
            (row["id"], row.get("name"), row.get("category"), row.get("type"), row.get("latitude"), row.get("longitude"))
            for row in json.loads(parts["source/poi"])
        ],
    )
    guide = json.loads(parts["asset/guide/attractions.json"])
    cur.executemany(
        """INSERT INTO mm_ops.guide_place(station_id, name, category, poi, closer_platform, lat, lon, payload)
           VALUES (%s,%s,%s,%s,%s,%s,%s,%s)
           ON CONFLICT (station_id, name, category) DO UPDATE SET
             poi=EXCLUDED.poi, closer_platform=EXCLUDED.closer_platform,
             lat=EXCLUDED.lat, lon=EXCLUDED.lon, payload=EXCLUDED.payload""",
        [
            (
                place["s"], place["n"], place.get("c") or "", place.get("poi"), place.get("p"),
                place.get("lat"), place.get("lon"), json.dumps(place, ensure_ascii=False),
            )
            for place in guide["places"]
        ],
    )
    cur.executemany(
        """INSERT INTO mm_ops.facility(station_id, kind, note, payload) VALUES (%s,%s,%s,%s)
           ON CONFLICT (station_id, kind, note) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (fac["s"], fac["k"], fac.get("t") or "", json.dumps(fac, ensure_ascii=False))
            for fac in guide.get("facilities", [])
        ],
    )
    stories = json.loads(parts["asset/guide/stories.json"])
    story_rows = stories["stories"] if isinstance(stories, dict) and "stories" in stories else stories
    story_items = []
    if isinstance(story_rows, dict):
        story_items = [(int(sid), json.dumps(payload, ensure_ascii=False)) for sid, payload in story_rows.items()]
    elif isinstance(story_rows, list):
        for payload in story_rows:
            sid = payload.get("s") or payload.get("station") or payload.get("id")
            if sid is not None:
                story_items.append((int(sid), json.dumps(payload, ensure_ascii=False)))
    if story_items:
        cur.executemany(
            """INSERT INTO mm_ops.story(station_id, payload) VALUES (%s,%s)
               ON CONFLICT (station_id) DO UPDATE SET payload=EXCLUDED.payload""",
            story_items,
        )
    cur.executemany(
        """INSERT INTO mm_ops.bus_stop(id, payload) VALUES (%s,%s)
           ON CONFLICT (id) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (str(row["کد ایستگاه"]), json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/bus_stops"])
        ],
    )
    cur.executemany(
        """INSERT INTO mm_ops.bus_route(id, payload) VALUES (%s,%s)
           ON CONFLICT (id) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (str(row["شناسه مسیر"]), json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/bus_routes"])
        ],
    )
    cur.executemany(
        """INSERT INTO mm_ops.bus_stop_route(id, stop_id, route_id, payload) VALUES (%s,%s,%s,%s)
           ON CONFLICT (id) DO UPDATE SET stop_id=EXCLUDED.stop_id, route_id=EXCLUDED.route_id, payload=EXCLUDED.payload""",
        [
            (
                f"{row['شناسه']}|{row['کد ایستگاه']}|{row['شناسه مسیر']}|{row.get('جهت') or ''}|{i}",
                str(row["کد ایستگاه"]),
                str(row["شناسه مسیر"]),
                json.dumps(row, ensure_ascii=False),
            )
            for i, row in enumerate(json.loads(parts["source/bus_stops_by_route"]))
        ],
    )
    cur.executemany(
        """INSERT INTO mm_ops.source_map(station_id, payload) VALUES (%s,%s)
           ON CONFLICT (station_id) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (int(row["station_id"]), json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/source_map"])
        ],
    )
    cur.executemany(
        """INSERT INTO mm_ops.brt_pattern(route_id, payload) VALUES (%s,%s)
           ON CONFLICT (route_id) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (row["route_id"], json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/patterns"])
        ],
    )
    cur.executemany(
        """INSERT INTO mm_ops.interchange_review(metro_id, platform_id, line_id, direction, payload)
           VALUES (%s,%s,%s,%s,%s)
           ON CONFLICT (metro_id, platform_id, line_id, direction) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (row["metro_id"], row["platform_id"], row["line_id"], row["direction"], json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/interchange_review"])
        ],
    )
    cur.executemany(
        """INSERT INTO mm_ops.map_asset(name, sha256, payload) VALUES (%s,%s,%s)
           ON CONFLICT (name) DO UPDATE SET sha256=EXCLUDED.sha256, payload=EXCLUDED.payload""",
        [(name, sha(payload), payload) for name, payload in parts.items() if name.startswith("asset/map/")],
    )
    cities = {}
    for line in rows_of(parts, "line"):
        cities[line["network"]] = line["network"]
    for network in cities:
        slug = {
            "متروی تهران": "tehran",
            "تندروی تهران": "tehran",
            "متروی کرج": "karaj",
            "متروی مشهد": "mashhad",
            "متروی اصفهان": "isfahan",
            "متروی شیراز": "shiraz",
            "متروی تبریز": "tabriz",
        }.get(network, network)
        cur.execute(
            """INSERT INTO mm_ops.city(id, name_fa, network) VALUES (%s,%s,%s)
               ON CONFLICT (id) DO UPDATE SET name_fa=EXCLUDED.name_fa, network=EXCLUDED.network""",
            (slug, network, network),
        )
    counts = {}
    for table in (
        "station", "line", "route", "route_stop", "brt_platform", "transfer", "guide_place",
        "facility", "poi_source", "bus_stop", "map_asset",
    ):
        cur.execute(f"select count(*) from mm_ops.{table}")
        counts[table] = cur.fetchone()[0]
    digest = hashlib.sha256(json.dumps(counts, sort_keys=True).encode()).hexdigest()
    cur.execute(
        """INSERT INTO mm_ops.import_log(source, row_count, sha256) VALUES (%s,%s,%s)
           ON CONFLICT (source) DO UPDATE SET imported_at=now(), row_count=EXCLUDED.row_count, sha256=EXCLUDED.sha256""",
        ("catalog", sum(counts.values()), digest),
    )
    return counts


def apply_schema_safe(cur) -> None:
    cur.execute("select 1 from pg_roles where rolname='anon'")
    if not cur.fetchone():
        cur.execute("create role anon nologin")
    cur.execute("select 1 from pg_roles where rolname='authenticated'")
    if not cur.fetchone():
        cur.execute("create role authenticated nologin")
    cur.execute((HERE / "mm_ops.sql").read_text(encoding="utf-8"))


def snapshot_network(cur) -> dict:
    tables = {}
    for name, fields in FIELDS.items():
        cols = fields.split(",")
        order = {
            "line": 'id COLLATE "C"',
            "route": 'id COLLATE "C"',
            "route_stop": 'route_id COLLATE "C", seq',
            "tt_pattern_stop": "pattern_id, seq",
            "tt_trip": "pattern_id, trip_no",
            "geo_track": 'line_id COLLATE "C", station_a, station_b, seq',
            "track_bend": 'line_id COLLATE "C", station_a, station_b, seq',
            "cell_station": 'mcc COLLATE "C", mnc COLLATE "C", rat COLLATE "C", cid, station_id',
            "neighbor_station": 'mcc COLLATE "C", mnc COLLATE "C", rat COLLATE "C", arfcn, pci, station_id',
            "line_time": 'line_id COLLATE "C"',
            "meta": 'key COLLATE "C"',
        }.get(name, cols[0])
        cur.execute(f"select {fields} from mm_ops.{name} order by {order}")
        tables[name] = {"columns": cols, "rows": [list(row) for row in cur.fetchall()]}
    return tables


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dsn")
    parser.add_argument("--live", action="store_true")
    args = parser.parse_args()
    version, parts = collect()
    if args.live:
        conn = connect_live()
    elif args.dsn:
        conn = connect_dsn(args.dsn)
    else:
        raise SystemExit("pass --dsn for local PostgreSQL or --live after a verified backup")
    with conn, conn.cursor() as cur:
        first = import_all(cur, version, parts)
        second = import_all(cur, version, parts)
        if first != second:
            raise SystemExit(f"import is not idempotent: {first} vs {second}")
        snap = snapshot_network(cur)
        from reference_catalog import encode, network

        local = network()[1]
        mismatches = [
            name for name in FIELDS
            if [[("" if v is None else str(v)) for v in row] for row in snap[name]["rows"]]
            != [[("" if v is None else str(v)) for v in row] for row in local[name]["rows"]]
        ]
        conn.commit()
    print(json.dumps({"counts": first, "snapshot_mismatches": mismatches, "data_version": version}, ensure_ascii=False))
    if mismatches:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
