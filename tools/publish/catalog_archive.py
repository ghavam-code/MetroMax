"""Consistent PostgreSQL custom archive. Verification always uses a fresh local cluster."""
import argparse
from contextlib import contextmanager
import socket
import secrets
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
SCHEMAS = ["mm_ops", "mm_reference", "public", "metromax_private"]


def checksum(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


@contextmanager
def local_cluster(folder):
    """Use a disposable loopback-only server matching the selected PostgreSQL tools."""
    if BIN == Path(pgserver.__file__).parent / "pginstall/bin":
        server = pgserver.get_server(folder)
        try:
            yield server.get_uri()
        finally:
            server.cleanup()
        return
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    ctl = [str(BIN / "pg_ctl"), "-D", str(folder)]
    token = secrets.token_hex(32)
    with TemporaryDirectory() as credentials:
        password = Path(credentials) / "temporary"
        password.write_text(token, encoding="ascii")
        subprocess.run([str(BIN / "initdb"), "-D", str(folder), "-U", "postgres", "-A", "scram-sha-256",
                        "--pwfile", str(password), "--locale=C", "-E", "UTF8"],
                       check=True, stdout=subprocess.DEVNULL)
    subprocess.run(ctl + ["-l", str(folder / "pg.log"), "-o", f"-p {port} -h 127.0.0.1", "-w", "start"],
                   check=True, stdout=subprocess.DEVNULL)
    previous = os.environ.get("PGPASSWORD")
    try:
        os.environ["PGPASSWORD"] = token
        yield f"postgresql://postgres@127.0.0.1:{port}/postgres"
    finally:
        if previous is None:
            del os.environ["PGPASSWORD"]
        else:
            os.environ["PGPASSWORD"] = previous
        subprocess.run(ctl + ["-m", "fast", "-w", "stop"], check=True, stdout=subprocess.DEVNULL)


def auth_dependencies(conn):
    """Retain only referenced UUIDs needed to enforce cross-schema foreign keys locally."""
    refs = conn.execute("""select n.nspname,c.relname,a.attname from pg_constraint f
        join pg_class c on c.oid=f.conrelid join pg_namespace n on n.oid=c.relnamespace
        join pg_attribute a on a.attrelid=c.oid and a.attnum=f.conkey[1]
        where f.confrelid=to_regclass('auth.users') and n.nspname=any(%s)""", (SCHEMAS,)).fetchall()
    ids = set()
    for schema, table, column in refs:
        query = sql.SQL("select distinct {} from {}").format(sql.Identifier(column), sql.Identifier(schema, table))
        ids.update(str(value) for value, in conn.execute(query) if value is not None)
    return sorted(ids)


def inventory(conn, schemas=SCHEMAS):
    """Include SQL types and a sorted multiset of typed row fingerprints, including NULLs."""
    conn.execute("set local time zone 0")
    conn.execute("set local extra_float_digits=3")
    tables = {}
    columns = conn.execute("""
        select table_schema,table_name,column_name,udt_schema,udt_name,data_type
        from information_schema.columns join pg_tables on schemaname=table_schema and tablename=table_name
        where table_schema=any(%s) order by 1,2,ordinal_position
    """, (schemas,)).fetchall()
    grouped = {}
    for schema, name, *column in columns:
        grouped.setdefault((schema, name), []).append(column)
    # Aggregate digests server-side to avoid a remote round trip per cursor operation.
    for schema, name in grouped:
        ident = sql.Identifier(schema, name)
        query = sql.SQL("""select count(*), encode(sha256(coalesce(string_agg(h,''::bytea order by h),
                           ''::bytea)), 'hex') from
                           (select sha256(convert_to(row_to_json(t)::text,'UTF8')) h from {} t) hashes""").format(ident)
        count, digest = conn.execute(query).fetchone()
        tables[f"{schema}.{name}"] = dict(columns=grouped[schema, name], rows=count, sha256=digest)
    return tables


def archive(conn, full=False):
    now = datetime.now(timezone.utc)
    folder = ROOT / "backup" / now.strftime("supabase-%Y%m%d-%H%M%S-%f")
    folder.mkdir(parents=True, exist_ok=False)
    if os.name == "nt":
        account = subprocess.check_output(["whoami"], text=True).strip()
        subprocess.run(["icacls", str(folder), "/inheritance:r", "/grant:r", account + ":(OI)(CI)F"],
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    else:
        folder.chmod(0o700)
    path = folder / "catalog.dump"
    conn.execute("set transaction isolation level repeatable read, read only")
    snapshot = conn.execute("select pg_export_snapshot()").fetchone()[0]
    params = conn.info.get_parameters()
    params.pop("password", None)
    env = {**os.environ, "PGPASSWORD": conn.info.password or ""}
    command = [str(BIN / "pg_dump"), "-Fc", "-w", "--extra-float-digits=3", "--snapshot", snapshot, "-f", str(path),
               "-d", psycopg.conninfo.make_conninfo(**params)]
    filtered = command.copy()
    for schema in SCHEMAS:
        filtered.extend(["-n", schema])
    run_dump(conn, filtered, env)
    if full:
        # Keep the application archive independently restorable without hosted extensions.
        entire = folder / "database.dump"
        command[command.index("-f") + 1] = str(entire)
        try:
            run_dump(conn, command, env)
        except Exception:
            entire.unlink(missing_ok=True)
            raise
    finish_archive(conn, folder, path, now, full)
    return folder


def run_dump(conn, command, env):
    # Keep the originating transaction alive while pg_dump reads its exported snapshot.
    with subprocess.Popen(command, env=env, stderr=subprocess.PIPE) as dump:
        try:
            while True:
                try:
                    _, stderr = dump.communicate(timeout=30)
                    break
                except subprocess.TimeoutExpired:
                    conn.execute("select 1").fetchone()
        except BaseException:
            dump.kill()
            dump.communicate()
            raise
    if dump.returncode:
        reason = stderr.decode(errors="replace").lower()
        known = ("version mismatch", "permission denied", "timeout", "ssl error", "invalid snapshot",
                 "invalid connection option", "connection refused", "connection reset", "server closed")
        raise RuntimeError(next((k for k in known if k in reason), "pg_dump failed"))


def finish_archive(conn, folder, path, now, full):
    tables = inventory(conn)
    dependencies = folder / "dependencies.json"
    dependencies.write_text(json.dumps(auth_dependencies(conn)), encoding="utf8")
    if not all(any(key.startswith(s + ".") for key in tables) for s in SCHEMAS[:2]):
        raise ValueError("Missing private tables")
    manifest = dict(extra_float_digits=3, dependencies=checksum(dependencies), created=now.isoformat(), version=conn.info.server_version, tables=tables,
                    bytes=path.stat().st_size, sha256=checksum(path))
    if full:
        entire = folder / "database.dump"
        manifest["database"] = dict(bytes=entire.stat().st_size, sha256=checksum(entire))
    (folder / "archive.json").write_text(json.dumps(manifest, indent=2), encoding="utf8")


def verify(folder, rehearse=False, local_check=None):
    spec = json.loads((folder / "archive.json").read_text(encoding="utf8"))
    path = folder / "catalog.dump"
    if path.stat().st_size != spec["bytes"] or checksum(path) != spec["sha256"]:
        raise ValueError("Archive integrity failure")
    if "database" in spec:
        entire = folder / "database.dump"
        if entire.stat().st_size != spec["database"]["bytes"] or checksum(entire) != spec["database"]["sha256"]:
            raise ValueError("Full database integrity failure")
        # Read and decompress every entry without executing hosted extension SQL locally.
        subprocess.run([str(BIN / "pg_restore"), "--file=-", str(entire)],
                       stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, check=True)
    with TemporaryDirectory() as temp, local_cluster(Path(temp)) as uri:
        with psycopg.connect(uri) as conn:
            conn.execute("drop schema public restrict")
            for role in ("anon", "authenticated", "service_role", "supabase_admin", "authenticator",
                         "metromax_monitor", "metromax_account_worker"):
                conn.execute(sql.SQL("create role {} nologin").format(sql.Identifier(role)))
            if "dependencies" in spec and any(k.startswith("public.") for k in spec["tables"]):
                dep = folder / "dependencies.json"
                if checksum(dep) != spec["dependencies"]:
                    raise ValueError("Dependency integrity failure")
                conn.execute("create schema auth")
                conn.execute("create table auth.users(id uuid primary key)")
                conn.execute("create function auth.uid() returns uuid language sql as "
                             "$$select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid$$")
                conn.execute("create schema extensions")
                conn.execute("create extension pgcrypto schema extensions")
                conn.execute('create extension "uuid-ossp" schema extensions')
                with conn.cursor() as cur:
                    cur.executemany("insert into auth.users values (%s)", [(v,) for v in json.loads(dep.read_text())])
        result = subprocess.run([str(BIN / "pg_restore"), "--single-transaction", "--no-owner",
                                 "-d", uri, str(path)], stderr=subprocess.PIPE)
        if result.returncode:
            import re
            error = result.stderr.decode(errors="replace")
            match = re.search(r'ERROR:\s+((?:schema|role|function|type|relation|extension|operator) [a-zA-Z0-9_."(), ]{1,110}(?:does not exist|already exists))', error)
            raise ValueError(match[1] if match else "pg_restore failed")
        with psycopg.connect(uri) as conn:
            actual = inventory(conn)
        if actual != spec["tables"]:
            fields = ("columns", "rows", "sha256")
            mismatches = {name: [key for key in fields if actual.get(name, {}).get(key)
                                  != spec["tables"].get(name, {}).get(key)]
                          for name in set(actual) | set(spec["tables"]) if actual.get(name) != spec["tables"].get(name)}
            raise ValueError("Content or column mismatch: " + json.dumps(mismatches, sort_keys=True))
        receipt = {"verified_tables": len(actual), "bytes": spec["bytes"],
                   "manifest": checksum(folder / "archive.json")}
        (folder / "verified.json").write_text(json.dumps(receipt), encoding="utf8")
        print(json.dumps(receipt), flush=True)
        if local_check:
            with psycopg.connect(uri) as restored:
                local_check(restored)
                restored.rollback()
        if rehearse:
            from upgrade_ops import upgrade
            with psycopg.connect(uri) as local, local.cursor() as cur:
                preview = upgrade(cur)
                local.rollback()
                applied = upgrade(cur, preview["plan"])
                print(json.dumps(applied), flush=True)
                local.rollback()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument("--backup", action="store_true", help="Read configured Supabase via TLS")
    action.add_argument("--verify", type=Path, help="Trusted archive directory")
    parser.add_argument("--bin", type=Path, help="PostgreSQL bin directory matching server major version")
    parser.add_argument("--rehearse", action="store_true", help="Exercise the private migration on the restored copy")
    parser.add_argument("--full", action="store_true", help="Also dump the entire database from the same snapshot")
    args = parser.parse_args()
    if args.bin:
        BIN = args.bin.resolve(strict=True)
    if args.full and not args.backup:
        parser.error("--full requires --backup")
    if args.backup:
        from online_db import connect
        with connect() as db:
            print(archive(db, full=args.full))
    else:
        verify(args.verify, args.rehearse)
