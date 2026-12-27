"""Build the private catalog from operational PostgreSQL alone. Default is read-only."""
import argparse
import csv
import io
import json
import zlib

from asset_order import arrange

from import_ops import connect_dsn, connect_live, csv_rows, snapshot_network
from reference_catalog import encode, mobile, revision, sha, stage


def records(cur, query):
    cur.execute(query)
    names = [col.name for col in cur.description]
    return [dict(zip(names, row)) for row in cur]


def csv_asset(cur, query, order=None):
    cur.execute(query)
    out = io.StringIO(newline="")
    writer = csv.writer(out, lineterminator="\n")
    writer.writerow([col.name for col in cur.description])
    if order:
        columns = [col.name for col in cur.description]
        rows = [dict(zip(columns, row)) for row in cur]
        arrange(order, "transfers", rows)
        writer.writerows(row.values() for row in rows)
    else:
        writer.writerows(cur)
    return out.getvalue().encode()


def guide_assets(cur, parts):
    cur.execute("select name,payload from mm_ops.guide_header")
    headers = dict(cur.fetchall())
    guide = headers["attractions"]
    cur.execute("select platform_id::text,logical_id from mm_ops.brt_platform order by platform_id")
    guide["brtLogical"] = dict(cur.fetchall())
    places = records(cur, 'select station_id as s,name as n,category as c,poi,closer_platform as p,'
                          'lat,lon,payload from mm_ops.guide_place order by station_id,name collate "C",category collate "C"')
    for row in places:
        payload = row.pop("payload")
        for field, value in row.items():
            if field in payload or value is not None:
                payload[field] = value
        guide.setdefault("places", []).append(payload)
    cur.execute('select station_id,kind,note,payload from mm_ops.facility order by station_id,kind collate "C",note collate "C"')
    for station, kind, note, payload in cur:
        payload.update(s=station, k=kind)
        if note or "t" in payload:
            payload["t"] = note
        guide.setdefault("facilities", []).append(payload)
    cur.execute("select station_id,payload from mm_ops.story order by station_id")
    stories = []
    for sid, payload in cur:
        field = next(k for k in ("s", "station", "id") if k in payload)
        payload[field] = sid
        stories.append(payload)
    order = headers.get("asset_order", {})
    for group in ("places", "facilities"):
        arrange(order, group, guide.get(group, []))
    arrange(order, "stories", stories)
    parts["asset/guide/attractions.json"] = encode(guide)
    parts["asset/guide/stories.json"] = encode(dict(headers["stories"], stories=stories))
    return order


def snapshot(cur):
    """Call within one repeatable-read transaction. Only network rows enter mobile()."""
    cur.execute("set local extra_float_digits=3")
    tables = snapshot_network(cur)
    for name in ("cell_station", "neighbor_station"):
        index = tables[name]["columns"].index("p")
        if any(row[index] is not None and (type(row[index]) is not float or not 0 <= row[index] <= 1)
               for row in tables[name]["rows"]):
            raise ValueError(f"Unmigrated or invalid probabilities: {name}")
    version = int(dict(tables["meta"]["rows"])["data_version"])
    bundle = mobile(version, tables)
    parts = {"network/" + k: encode(v) for k, v in tables.items()}
    order = guide_assets(cur, parts)
    for name, query in {
        "database/brt_platforms": "select platform_id,logical_id from mm_ops.brt_platform order by platform_id",
        "database/brt_legacy_ids": "select old_id,old_name,new_id,status,candidates from mm_ops.brt_legacy order by old_id",
        "database/brt_transfers": 'select metro_id,platform_id,line_id,direction,walk_m,walk_s,enter,exit,valid,note '
                                  'from mm_ops.transfer where valid=1 and (enter=1 or exit=1) '
                                  'order by metro_id,platform_id,line_id collate "C",direction collate "C"',
        "station_search_aliases": 'select station_id as id,alias,note from mm_ops.search_alias order by station_id,alias collate "C"',
    }.items():
        parts["asset/" + name + ".csv"] = csv_asset(cur, query, order if name == "database/brt_transfers" else None)
    parts["source/transfers"] = encode(csv_rows(parts["asset/database/brt_transfers.csv"]))
    parts["source/poi"] = encode(records(cur, "select id,name,category,type,latitude,longitude from mm_ops.poi_source order by id"))
    for source, table in {
        "patterns": "brt_pattern", "source_map": "source_map", "interchange_review": "interchange_review",
        "bus_routes": "bus_route", "bus_stops": "bus_stop", "bus_stops_by_route": "bus_stop_route",
    }.items():
        cur.execute(f'select payload from mm_ops.{table} order by payload::text collate "C"')
        parts["source/" + source] = encode([row[0] for row in cur])
    cur.execute("select name,sha256,payload from mm_ops.map_asset", binary=True)
    for name, digest, data in cur:
        if not name.startswith("asset/map/") or sha(data) != digest:
            raise ValueError("Invalid map asset")
        parts[name] = bytes(data)
    return version, parts, dict(canonical=sha(encode(tables)), gzip=sha(bundle),
                                size=len(bundle), zlib=zlib.ZLIB_RUNTIME_VERSION)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--dsn")
    source.add_argument("--live", action="store_true")
    parser.add_argument("--stage", metavar="EXPECTED_REVISION")
    args = parser.parse_args()
    with (connect_live() if args.live else connect_dsn(args.dsn)) as conn, conn.cursor() as cur:
        cur.execute("set transaction isolation level repeatable read" + ("" if args.stage else ", read only"))
        version, parts, stats = snapshot(cur)
        digest = revision(version, parts)
        if args.stage:
            if digest != args.stage:
                raise ValueError("Snapshot changed since preview")
            stage(cur, version, parts)
        print(json.dumps(dict(stats, version=version, revision=digest)))


if __name__ == "__main__":
    main()
