"""Idempotent import of the current catalog into private mm_ops. Default is local only.

    python tools/publish/import_ops.py --dsn postgresql://...
    python tools/publish/with_password.py import_ops.py --live
"""
from __future__ import annotations

import argparse
import csv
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


def load_network(cur, parts):
    """COPY into empty constrained staging tables so duplicate source keys fail."""
    for name, fields in FIELDS.items():
        table = json.loads(parts["network/" + name])
        if table["columns"] != fields.split(","):
            raise ValueError(f"Unexpected columns: {name}")
        with cur.copy(f"COPY pg_temp.{name} ({fields}) FROM STDIN") as stream:
            for row in table["rows"]:
                stream.write_row(row)


def load_transfers(cur, transfers):
    """The full catalog and an Excel-only review share one transfer mapping."""
    cur.executemany(
        """INSERT INTO pg_temp.transfer(metro_id, platform_id, line_id, direction, walk_m, walk_s, enter, exit, valid, note)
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


def load_rows(cur, parts) -> None:
    load_network(cur, parts)
    platforms = csv_rows(parts["asset/database/brt_platforms.csv"])
    cur.executemany(
        """INSERT INTO pg_temp.brt_platform(platform_id, logical_id) VALUES (%s,%s)
           ON CONFLICT (platform_id) DO UPDATE SET logical_id=EXCLUDED.logical_id""",
        [(int(r["platform_id"]), int(r["logical_id"])) for r in platforms],
    )
    legacy = csv_rows(parts["asset/database/brt_legacy_ids.csv"])
    if legacy:
        keys = list(legacy[0])
        cur.executemany(
            """INSERT INTO pg_temp.brt_legacy(old_id, old_name, new_id, status, candidates)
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
    load_transfers(cur, csv_rows(parts["asset/database/brt_transfers.csv"]))
    aliases = csv_rows(parts["asset/station_search_aliases.csv"])
    if aliases:
        alias_cols = list(aliases[0])
        cur.executemany(
            """INSERT INTO pg_temp.search_alias(station_id, alias, note) VALUES (%s,%s,%s)
               ON CONFLICT DO NOTHING""",
            [(int(r[alias_cols[0]]), r[alias_cols[1]], r.get("note")) for r in aliases],
        )
    cur.executemany(
        """INSERT INTO pg_temp.poi_source(id, name, category, type, latitude, longitude)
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
        """INSERT INTO pg_temp.guide_place(station_id, name, category, poi, closer_platform, lat, lon, payload)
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
        """INSERT INTO pg_temp.facility(station_id, kind, note, payload) VALUES (%s,%s,%s,%s)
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
            """INSERT INTO pg_temp.story(station_id, payload) VALUES (%s,%s)
               ON CONFLICT (station_id) DO UPDATE SET payload=EXCLUDED.payload""",
            story_items,
        )
    cur.executemany(
        """INSERT INTO pg_temp.bus_stop(id, payload) VALUES (%s,%s)
           ON CONFLICT (id) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (str(row["کد ایستگاه"]), json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/bus_stops"])
        ],
    )
    cur.executemany(
        """INSERT INTO pg_temp.bus_route(id, payload) VALUES (%s,%s)
           ON CONFLICT (id) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (str(row["شناسه مسیر"]), json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/bus_routes"])
        ],
    )
    cur.executemany(
        """INSERT INTO pg_temp.bus_stop_route(id, stop_id, route_id, payload) VALUES (%s,%s,%s,%s)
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
        """INSERT INTO pg_temp.source_map(station_id, payload) VALUES (%s,%s)
           ON CONFLICT (station_id) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (int(row["station_id"]), json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/source_map"])
        ],
    )
    cur.executemany(
        """INSERT INTO pg_temp.brt_pattern(route_id, payload) VALUES (%s,%s)
           ON CONFLICT (route_id) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (row["route_id"], json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/patterns"])
        ],
    )
    cur.executemany(
        """INSERT INTO pg_temp.interchange_review(metro_id, platform_id, line_id, direction, payload)
           VALUES (%s,%s,%s,%s,%s)
           ON CONFLICT (metro_id, platform_id, line_id, direction) DO UPDATE SET payload=EXCLUDED.payload""",
        [
            (row["metro_id"], row["platform_id"], row["line_id"], row["direction"], json.dumps(row, ensure_ascii=False))
            for row in json.loads(parts["source/interchange_review"])
        ],
    )
    cur.executemany(
        """INSERT INTO pg_temp.map_asset(name, sha256, payload) VALUES (%s,%s,%s)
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
            """INSERT INTO pg_temp.city(id, name_fa, network) VALUES (%s,%s,%s)
               ON CONFLICT (id) DO UPDATE SET name_fa=EXCLUDED.name_fa, network=EXCLUDED.network""",
            (slug, network, network),
        )
    from asset_order import ordering
    order = ordering(guide, stories, csv_rows(parts["asset/database/brt_transfers.csv"]))
    cur.execute("insert into pg_temp.guide_header values ('asset_order',%s)", (json.dumps(order),))
    for name, document, excluded in (
        ("attractions", guide, {"places", "facilities", "brtLogical"}),
        ("stories", stories, {"stories"}),
    ):
        metadata = {k: v for k, v in document.items() if k not in excluded}
        cur.execute("insert into pg_temp.guide_header(name,payload) values(%s,%s)",
                    (name, json.dumps(metadata, ensure_ascii=False)))


def apply_schema_safe(cur) -> None:
    cur.execute("select 1 from pg_roles where rolname='anon'")
    if not cur.fetchone():
        cur.execute("create role anon nologin")
    cur.execute("select 1 from pg_roles where rolname='authenticated'")
    if not cur.fetchone():
        cur.execute("create role authenticated nologin")
    cur.execute((HERE / "mm_ops.sql").read_text(encoding="utf-8"))
    from fix_ops_probability import migrate
    migrate(cur)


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
    from ops_sync import synchronize
    parser = argparse.ArgumentParser(description="Preview or apply a reviewed full catalog")
    parser.add_argument("--dsn")
    parser.add_argument("--live", action="store_true")
    parser.add_argument("--apply", metavar="PLAN_SHA256")
    parser.add_argument("--disable", action="append", default=[], help="Exact reviewed key from preview")
    parser.add_argument("--review-xlsx", type=Path, help="Review only explicit workbook decisions against mm_ops")
    args = parser.parse_args()
    if bool(args.live) == bool(args.dsn):
        parser.error("choose either --dsn or --live")
    if not args.review_xlsx:
        version, parts = collect()
    with (connect_live() if args.live else connect_dsn(args.dsn)) as conn, conn.cursor() as cur:
        if args.review_xlsx:
            from ops_review import review
            result = review(cur, args.review_xlsx, args.apply)
        else:
            result = synchronize(cur, version, parts, args.apply, args.disable)
        if not args.apply:
            conn.rollback()
        print(json.dumps(result))


if __name__ == "__main__":
    main()
