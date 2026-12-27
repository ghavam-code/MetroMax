"""Round-trip the shipped database with server-only inputs from a verified local archive."""
import argparse
import json
from pathlib import Path
from tempfile import TemporaryDirectory

import pgserver
import psycopg

from catalog_archive import archive, verify
from fix_ops_probability import migrate
from import_ops import csv_rows, snapshot_network
from ops_sync import synchronize
from ops_snapshot import snapshot
from ops_review import review
from reference_catalog import ASSETS, canonical_text, encode, mobile, network, sha
from restore_mm_reference import restore
from test_restore_local import latest_payload_backup


def apply(conn, version, parts):
    with conn.cursor() as cur:
        preview = synchronize(cur, version, parts)
        conn.rollback()
        result = synchronize(cur, version, parts, preview["plan"], preview["disable"])
        conn.commit()
        return result


def review_test(conn):
    """Reject one side, then repeat the same private workbook in a temporary directory."""
    from openpyxl import Workbook
    from brt_transfer_import import DEFAULT_XLSX

    with conn.cursor() as cur, TemporaryDirectory() as temp:
        if DEFAULT_XLSX.exists():
            result = review(cur, DEFAULT_XLSX)
            print("Owner workbook preview", result["decisions"], flush=True)
            conn.rollback()
        path = Path(temp) / "review.xlsx"
        book = Workbook()
        sheet = book.active
        sheet.title = "بررسی سکوها"
        sheet.append(["نظر مترو به سکو", "نظر سکو به مترو", "زمان پیشنهادی (ثانیه)", "یادداشت",
                      "شناسه مترو", "شناسه سکو", "خط", "جهت", "متر مستقیم"])
        sheet.append(["رد", None, None, "test", 142, 105429, 103, "B", 115.09])
        book.save(path)
        for expected in (True, False):
            plan = review(cur, path)["plan"]
            conn.rollback()
            if review(cur, path, plan)["applied"] != expected:
                raise ValueError("Non-idempotent review")
            conn.commit()
        cur.execute("select enter,exit from mm_ops.transfer where metro_id=142 and platform_id=105429")
        if cur.fetchone() != (1, 0):
            raise ValueError("Incorrect transfer direction")
        conn.commit()


def check(conn):
    version, local = network()
    parts = {"network/" + name: encode(obj) for name, obj in local.items()}
    for name, value in conn.execute(
        "select name,payload from mm_reference.part where revision=(select digest from "
        "mm_reference.revision order by created_at desc limit 1) and name like 'source/%'"
    ):
        parts[name] = bytes(value)
    for name in ("station_search_aliases.csv", "database/brt_legacy_ids.csv",
                 "database/brt_transfers.csv", "database/brt_platforms.csv",
                 "guide/attractions.json", "guide/stories.json"):
        parts["asset/" + name] = canonical_text((ASSETS / name).read_bytes())
    for path in (ASSETS / "map").glob("*.bin"):
        parts["asset/map/" + path.name] = path.read_bytes()
    key = "asset/database/brt_transfers.csv"
    parts["source/transfers"] = encode(csv_rows(parts[key]))
    first = apply(conn, version, parts)
    if not first["applied"] or apply(conn, version, parts)["applied"]:
        raise ValueError("Idempotency failure")
    with conn.cursor() as cur:
        migrate(cur, rollback=True)
        migrate(cur)
        snap = snapshot_network(cur)
        if encode(snap) != encode(local) or mobile(version, snap) != mobile(version, local):
            raise ValueError("Round trip failure")
        print(version, sha(encode(snap)), sha(mobile(version, snap)), flush=True)
    conn.commit()
    lines = parts[key].splitlines(keepends=True)
    reduced = dict(parts)
    reduced[key] = b"".join(lines[:-1])
    reduced["source/transfers"] = encode(csv_rows(reduced[key]))
    if apply(conn, version, reduced)["changes"]["transfer"]["disabled"] != 1:
        raise ValueError("Missing removal")
    count = conn.execute("select count(*) from mm_ops.transfer where valid=1").fetchone()[0]
    if count != len(lines) - 2 or not apply(conn, version, parts)["applied"]:
        raise ValueError("Transfer restore failure")
    with conn.cursor() as cur:
        cur.execute("update mm_ops.transfer set walk_s=walk_s+1")
        try:
            synchronize(cur, version, parts, "invalid")
        except ValueError as exc:
            if str(exc) != "Stale plan":
                raise
        else:
            raise ValueError("Stale plan accepted")
        conn.rollback()
        cur.execute("select count(*) from mm_ops.transfer where valid=1")
        if cur.fetchone()[0] != count + 1:
            raise ValueError("Rollback failed")
    print("transfers", len(lines)-1, count, len(lines)-1, flush=True)
    with conn.cursor() as cur:
        db_version, rebuilt, stats = snapshot(cur)
        if db_version != version or set(rebuilt) != set(parts) or stats["gzip"] != sha(mobile(version, local)):
            raise ValueError("Database-only projection mismatch")
        if len(csv_rows(rebuilt[key])) != count + 1:
            raise ValueError("Transfer projection mismatch")
        print(stats, flush=True)
    conn.commit()
    folder = archive(conn)
    conn.commit()
    review_test(conn)
    return folder


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--backup", type=Path)
    args = parser.parse_args()
    with TemporaryDirectory() as temp:
        server = pgserver.get_server(Path(temp))
        try:
            uri = server.get_uri()
            if not restore(args.backup or latest_payload_backup(), uri)["ok"]:
                raise ValueError("Invalid source backup")
            with psycopg.connect(uri) as conn:
                folder = check(conn)
        finally:
            server.cleanup()
    verify(folder)


if __name__ == "__main__":
    main()
