"""Stage versioned transit reference data. Default is local only; --stage never publishes."""

import argparse
import csv
import gzip
import hashlib
import json
import sqlite3
import sys
from contextlib import closing
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
ASSETS = ROOT / "android/app/src/main/assets"
# Matches ReferenceImport. A future column is never silently shipped.
FIELDS = {
    "line": "id,ref,name_fa,name_en,color,network,active",
    "station": "id,name_fa,name_en,lat,lon,underground,map_x,map_y,surface,active",
    "route": "id,line_id,name_fa,name_en",
    "route_stop": "route_id,seq,station_id,service,surface",
    "cell_station": "mcc,mnc,rat,cid,station_id,p,samples,line_id,route_id",
    "neighbor_station": "mcc,mnc,rat,arfcn,pci,station_id,p,samples",
    "meta": "key,value",
    "track_bend": "line_id,station_a,station_b,seq,x,y",
    "tt_pattern": "id,route_id,day_type,express",
    "tt_pattern_stop": "pattern_id,seq,station_id,offset_s",
    "tt_trip": "pattern_id,trip_no,start_s",
    "line_time": "line_id,hop_s,headway_day_s,headway_night_s,first_s,last_s",
    "geo_track": "line_id,station_a,station_b,seq,lat,lon",
}
# Deterministic row order. Stop sequences keep their published seq; they are not resorted by name.
ORDER = {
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
}


def encode(obj):
    return json.dumps(obj, ensure_ascii=False, separators=(",", ":"), allow_nan=False).encode()


def canonical_text(data: bytes) -> bytes:
    """Text assets are stored as UTF-8 with LF so Windows and Linux make the same revision."""
    if data.startswith(b"\xef\xbb\xbf"):
        data = data[3:]
    return data.replace(b"\r\n", b"\n").replace(b"\r", b"\n")


def sha(data):
    return hashlib.sha256(data).hexdigest()


def revision(version, parts):
    return sha(encode([version, sorted((name, sha(payload)) for name, payload in parts.items())]))


def network():
    """Only allowlisted public reference fields are eligible for network_rows_v1."""
    folder = ASSETS / "database"
    meta = json.loads((folder / "metro.meta.json").read_text(encoding="utf-8"))
    tables = {}
    with closing(sqlite3.connect((folder / "metro.db").as_uri() + "?mode=ro&immutable=1", uri=True)) as db:
        if db.execute("pragma integrity_check").fetchall() != [("ok",)]:
            raise ValueError("Invalid metro.db")
        for table, fields in FIELDS.items():
            cols = fields.split(",")
            if [r[1] for r in db.execute(f"pragma table_info({table})")] != cols:
                raise ValueError(f"Unexpected columns: {table}")
            rows = db.execute(f"SELECT {fields} FROM {table} ORDER BY {ORDER[table]}").fetchall()
            if not rows or (table != "meta" and len(rows) != meta["counts"][table]):
                raise ValueError(f"Bad row count: {table}")
            tables[table] = {"columns": cols, "rows": rows}
        for child, field, parent in [
            ("route", "line_id", "line"),
            ("route_stop", "route_id", "route"),
            ("route_stop", "station_id", "station"),
            ("tt_pattern", "route_id", "route"),
            ("tt_pattern_stop", "pattern_id", "tt_pattern"),
            ("tt_pattern_stop", "station_id", "station"),
            ("tt_trip", "pattern_id", "tt_pattern"),
            ("line_time", "line_id", "line"),
            ("cell_station", "station_id", "station"),
            ("neighbor_station", "station_id", "station"),
            *[
                (t, col, "station")
                for t in ("track_bend", "geo_track")
                for col in ("station_a", "station_b")
            ],
        ]:
            if db.execute(
                f"SELECT 1 FROM {child} WHERE {field} NOT IN (SELECT id FROM {parent}) LIMIT 1"
            ).fetchone():
                raise ValueError(f"Orphan: {child}.{field}")
    return meta["data_version"], tables


def mobile(version, tables):
    if set(tables) != set(FIELDS):
        raise ValueError("Unexpected mobile dataset")
    for name, fields in FIELDS.items():
        t = tables[name]
        if set(t) != {"columns", "rows"} or t["columns"] != fields.split(","):
            raise ValueError(name)
        if not t["rows"] or any(len(row) != len(t["columns"]) for row in t["rows"]):
            raise ValueError(f"Malformed rows: {name}")
    if int(dict(tables["meta"]["rows"])["data_version"]) != version:
        raise ValueError("Version mismatch")
    raw = encode(tables)
    data = gzip.compress(raw, compresslevel=9, mtime=0)
    if len(data) > 1_500_000 or len(raw) > 16 * 1024**2:
        raise ValueError("Mobile payload too large")
    return data


def reviewed_transfers(seed, shipped):
    """Rebuild the approved 164 overlay on the old seed. Reject unreviewed drift on either side."""
    import io
    import brt_transfer_import as transfer

    book = ROOT / "work/security-brt-release-164-qa/Metro-BRT-v3-approved.xlsx"
    items = transfer.read_excel(book)
    if len(items) != 137 or any(row[side] != "yes" for row in items for side in ("enter", "exit")):
        raise ValueError("Incomplete owner approvals")
    transfer.validate(items, *transfer.apk_network_args())
    approved, _ = transfer.apply_items(seed, items)
    if any(row not in approved for row in seed):
        raise ValueError("Existing seed changed")
    output = io.StringIO(newline="")
    writer = csv.DictWriter(output, fieldnames=transfer.FIELDS, lineterminator="\n")
    writer.writeheader()
    writer.writerows(approved)
    if output.getvalue().encode() != shipped:
        raise ValueError("Approved workbook and APK disagree")
    return approved


def collect():
    """Separate server-only catalog, APK resources and the signed network projection."""
    import openpyxl

    sys.path.insert(0, str(ROOT / "tools"))
    from metro_tools.brt.review import candidates

    version, tables = network()
    mobile(version, tables)
    parts = {"network/" + name: encode(obj) for name, obj in tables.items()}
    source = ROOT / "data/BRT_and_BUS_Tehran"
    with closing(
        sqlite3.connect((source / "old_database_2024").as_uri() + "?mode=ro&immutable=1", uri=True)
    ) as db:
        db.row_factory = sqlite3.Row
        rows = db.execute("select id,name,category,type,latitude,longitude from Poi order by id")
        parts["source/poi"] = encode([dict(r) for r in rows])
    with closing(
        openpyxl.load_workbook(source / "emulator_buseta_data_merged.xlsx", read_only=True, data_only=True)
    ) as book:
        sheets = {"bus_stops": "ایستگاه‌ها", "bus_routes": "خطوط", "bus_stops_by_route": "ایستگاه_خط"}
        for name, sheet in sheets.items():
            values = iter(book[sheet].values)
            header = next(values)
            if None in header or len(set(header)) != len(header):
                raise ValueError(f"Bad headers in {sheet}")
            records = [dict(zip(header, row)) for row in values]
            if not records:
                raise ValueError(f"Empty {sheet}")
            parts["source/" + name] = encode(records)
    for name in ("source_map", "patterns", "transfers"):
        with (ROOT / f"data/seed/brt/{name}.csv").open(encoding="utf-8-sig", newline="") as f:
            parts["source/" + name] = encode(list(csv.DictReader(f)))
    for name in (
        "station_search_aliases.csv",
        "database/brt_legacy_ids.csv",
        "database/brt_transfers.csv",
        "database/brt_platforms.csv",
        "guide/attractions.json",
        "guide/stories.json",
    ):
        parts["asset/" + name] = canonical_text((ASSETS / name).read_bytes())
    for path in sorted((ASSETS / "map").glob("*.bin")):
        parts["asset/map/" + path.name] = path.read_bytes()
    if parts["asset/database/brt_transfers.csv"].replace(b"\r\n", b"\n") != (
        ROOT / "data/seed/brt/transfers.csv"
    ).read_bytes().replace(b"\r\n", b"\n"):
        parts["source/transfers"] = encode(reviewed_transfers(
            json.loads(parts["source/transfers"]), parts["asset/database/brt_transfers.csv"]
        ))
    source_map = json.loads(parts["source/source_map"])
    logical = json.loads(parts["asset/guide/attractions.json"])["brtLogical"]
    for row in source_map:
        station = row["station_id"]
        if station in ("101152", "101130"):
            if logical[station] != 101130 or row["logical_id"] not in (station, "101130"):
                raise ValueError("Laleh grouping conflict")
            row["logical_id"] = "101130"
    parts["source/source_map"] = encode(source_map)
    active = [r for r in json.loads(parts["source/transfers"]) if r["valid"] == "1"]
    parts["source/interchange_review"] = encode(candidates(source_map=source_map, transfers=active))
    return version, parts


def verified_assets(cur, digest, include_maps=True, include_network=False):
    """Check all part hashes on PostgreSQL but transfer only the assets requested by the caller."""
    cur.execute("select data_version from mm_reference.revision where digest=%s", (digest,))
    row = cur.fetchone()
    if not row:
        raise ValueError("Unknown revision")
    cur.execute("select name,encode(sha256(payload),'hex') from mm_reference.part where revision=%s", (digest,))
    hashes = dict(cur.fetchall())
    if sha(encode([row[0], sorted(hashes.items())])) != digest:
        raise ValueError("Revision integrity failure")
    names = [name for name in hashes if
             (name.startswith("asset/") and (include_maps or not name.startswith("asset/map/")))
             or (include_network and name.startswith("network/"))]
    cur.execute("select name,payload from mm_reference.part where revision=%s and name=any(%s)",
                (digest, names), binary=True)
    assets = {name: bytes(payload) for name, payload in cur}
    if set(assets) != set(names) or any(sha(data) != hashes[name] for name, data in assets.items()):
        raise ValueError("Asset integrity failure")
    return row[0], assets


def read_revision(cur, digest):
    cur.execute("SELECT data_version FROM mm_reference.revision WHERE digest=%s", (digest,))
    row = cur.fetchone()
    if not row:
        raise ValueError("Unknown revision")
    cur.execute("SELECT name,payload FROM mm_reference.part WHERE revision=%s", (digest,), binary=True)
    parts = {name: bytes(payload) for name, payload in cur}
    if revision(row[0], parts) != digest:
        raise ValueError("Revision integrity failure")
    tables = {name: json.loads(parts["network/" + name]) for name in FIELDS}
    return row[0], mobile(row[0], tables)


def stage(cur, version, parts):
    """Call inside a single transaction. Earlier revisions remain available."""
    digest = revision(version, parts)
    cur.execute((HERE / "reference_catalog.sql").read_text(encoding="utf-8"))
    cur.execute(
        "INSERT INTO mm_reference.revision(digest,data_version) VALUES (%s,%s) "
        "ON CONFLICT DO NOTHING RETURNING digest",
        (digest, version),
    )
    if cur.fetchone():
        cur.executemany(
            "INSERT INTO mm_reference.part(revision,name,sha256,payload) VALUES (%s,%s,%s,%s)",
            [(digest, n, sha(b), b) for n, b in parts.items()],
        )
    read_revision(cur, digest)
    return digest


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--stage", action="store_true", help="store privately on owner's Supabase")
    args = parser.parse_args()
    version, parts = collect()
    print("network version", version, "parts", len(parts), "revision", revision(version, parts))
    if args.stage:
        from online_db import connect

        with connect() as conn, conn.cursor() as cur:
            stage(cur, version, parts)
        print("Private revision stored. No mobile release.")
