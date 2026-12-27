"""Consistent PostgreSQL custom archive. Verification always uses a fresh local cluster."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

import pgserver
import psycopg
from psycopg import sql

BIN = Path(pgserver.__file__).parent / "pginstall/bin"
ROOT = Path(__file__).resolve().parents[2]
SCHEMAS = ["mm_ops", "mm_reference", "public"]


def checksum(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def inventory(conn):
    """Include SQL types and a sorted multiset of typed row fingerprints, including NULLs."""
    conn.execute("set local time zone 0")
    tables = {}
    for schema, name in conn.execute(
        "select schemaname,tablename from pg_tables where schemaname=any(%s) order by 1,2",
        (SCHEMAS,),
    ).fetchall():
        ident = sql.Identifier(schema, name)
        columns = conn.execute(
            "select column_name,udt_schema,udt_name,data_type from information_schema.columns "
            "where table_schema=%s and table_name=%s order by ordinal_position", (schema, name)
        ).fetchall()
        digest = hashlib.sha256()
        # JSON array preserves field order and nulls. bytea uses lossless hexadecimal form.
        query = sql.SQL("select sha256(convert_to(row_to_json(t)::text,'UTF8')) from {} t order by 1").format(ident)
        count = 0
        with conn.cursor(name="archive_rows") as rows:
            rows.execute(query)
            for (value,) in rows:
                digest.update(value)
                count += 1
        tables[f"{schema}.{name}"] = dict(columns=[list(c) for c in columns], rows=count, sha256=digest.hexdigest())
    return tables


def archive(conn):
    now = datetime.now(timezone.utc)
    folder = ROOT / "backup" / now.strftime("supabase-%Y%m%d-%H%M%S-%f")
    folder.mkdir(parents=True, exist_ok=False)
    path = folder / "catalog.dump"
    conn.execute("set transaction isolation level repeatable read, read only")
    snapshot = conn.execute("select pg_export_snapshot()").fetchone()[0]
    params = conn.info.get_parameters()
    params.pop("password", None)
    env = {**os.environ, "PGPASSWORD": conn.info.password or ""}
    command = [str(BIN / "pg_dump"), "-Fc", "-w", "--snapshot", snapshot, "-f", str(path),
               "-d", psycopg.conninfo.make_conninfo(**params)]
    for schema in SCHEMAS:
        command.extend(["-n", schema])
    subprocess.run(command, env=env, check=True)
    tables = inventory(conn)
    if not all(any(key.startswith(s + ".") for key in tables) for s in SCHEMAS[:2]):
        raise ValueError("Missing private tables")
    manifest = dict(created=now.isoformat(), version=conn.info.server_version, tables=tables,
                    bytes=path.stat().st_size, sha256=checksum(path))
    (folder / "archive.json").write_text(json.dumps(manifest, indent=2), encoding="utf8")
    return folder


def verify(folder):
    spec = json.loads((folder / "archive.json").read_text(encoding="utf8"))
    path = folder / "catalog.dump"
    if path.stat().st_size != spec["bytes"] or checksum(path) != spec["sha256"]:
        raise ValueError("Archive integrity failure")
    with TemporaryDirectory() as temp:
        server = pgserver.get_server(Path(temp))
        try:
            uri = server.get_uri()
            with psycopg.connect(uri) as conn:
                # This empty schema belongs to the new disposable cluster only.
                conn.execute("drop schema public restrict")
                conn.execute("create role anon nologin")
                conn.execute("create role authenticated nologin")
            subprocess.run([str(BIN / "pg_restore"), "--single-transaction", "--no-owner",
                            "-d", uri, str(path)], check=True)
            with psycopg.connect(uri) as conn:
                actual = inventory(conn)
            if actual != spec["tables"]:
                raise ValueError("Content or column mismatch")
            print(json.dumps({"verified_tables": len(actual), "bytes": spec["bytes"]}))
        finally:
            server.cleanup()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument("--backup", action="store_true", help="Read configured Supabase via TLS")
    action.add_argument("--verify", type=Path, help="Trusted archive directory")
    args = parser.parse_args()
    if args.backup:
        from online_db import connect
        with connect() as db:
            print(archive(db))
    else:
        verify(args.verify)
