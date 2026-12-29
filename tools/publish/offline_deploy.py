"""Dry run by default. Rehearse on local PostgreSQL or check a restored archive."""
import argparse
import base64
import hashlib
import json
from pathlib import Path

from offline_files import android_key, verified_set, provision


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def migration(cur, folder, token):
    """Run inside an outer transaction. The caller owns commit and rollback."""
    rows = verified_set(folder, android_key())
    version = rows[0][0]
    payload = (folder / "network_rows_v1.gz").read_bytes()
    cur.execute("lock table public.data_version, public.reference_bundle in share mode")
    pointer = "select dataset,version,checksum_sha256 from public.data_version order by dataset"
    before = cur.execute(pointer).fetchall()
    result = cur.execute("""select checksum_sha256, data from public.reference_bundle
        where dataset='network_rows_v1' and version=%s""", (version,)).fetchall()
    require(result == [(hashlib.sha256(payload).hexdigest(), payload)], "Missing or incompatible network")
    sql = Path(__file__).with_name("offline_delivery.sql").read_text(encoding="utf8")
    require(sql.count("begin;") == sql.count("commit;") == 1 and sql.rstrip().endswith("commit;"),
            "Review transaction boundaries")
    cur.execute(sql.split("begin;", 1)[1].rsplit("commit;", 1)[0])
    existing = cur.execute("select name, package from mm_reference.offline_file where network=%s",
                           (version,)).fetchall()
    if existing:
        require(dict(existing) == {n: b for _, n, b in rows}, "Refuse replacement of immutable set")
    else:
        provision(cur, folder)
    for role in ("anon", "authenticated"):
        require(not cur.execute("select has_table_privilege(%s,'mm_reference.offline_file','select')",
                                (role,)).fetchone()[0], "Direct read granted")
        cur.execute("set local role " + role)
        def fetch(auth, network, name, offset=0):
            return cur.execute("select public.verified_offline_chunk(%s,%s,%s,%s)",
                               (auth, network, name, offset)).fetchone()[0]
        require(fetch("invalid", version, rows[0][1]) is None, "Invalid token accepted")
        require(fetch(token, -1, rows[0][1]) is None, "Invalid version accepted")
        for _, name, package in rows:
            for offset in range(0, len(package), 1048576):
                chunk = fetch(token, version, name, offset)
                require(chunk and chunk["size"] == len(package) and
                        base64.b64decode(chunk["data"]) == package[offset:offset + 1048576], "Chunk mismatch")
        cur.execute("reset role")
    require(cur.execute(pointer).fetchall() == before, "Public pointer changed")
    return version


def compare_ops(cur, folder):
    """Match signed assets and canonical network bytes against a read-only operational snapshot."""
    import gzip
    from ops_snapshot import snapshot, revision
    from reference_catalog import sha
    version, parts, stats = snapshot(cur)
    digest = revision(version, parts)
    cur.execute("select 1 from mm_reference.revision where digest=%s and data_version=%s", (digest, version))
    staged = bool(cur.fetchone())
    index = json.loads((folder / "index.json").read_text(encoding="utf8"))
    header = index.pop("network_rows_v1")["header"].split("|")
    network = gzip.decompress((folder / "network_rows_v1.gz").read_bytes())
    require(version == int(header[2]) and sha(network) == stats["canonical"], "Operational network mismatch")
    expected = {key[6:]: sha(value) for key, value in parts.items() if key.startswith("asset/")}
    actual = {key: value["header"].split("|")[-1] for key, value in index.items()}
    require(expected == actual, "Supplement mismatch: " + ", ".join(sorted(
        k for k in expected.keys() | actual.keys() if expected.get(k) != actual.get(k))))
    print("ops_match", version, len(expected), "min_app", int(header[4]), "staged", staged, "digest", digest)


def inspect_live(folder, version, compare=False):
    """Compare the signed local network and exposed roles without running migration SQL."""
    from online_db import connect
    digest = hashlib.sha256((folder / "network_rows_v1.gz").read_bytes()).hexdigest()
    with connect() as db, db.cursor() as cur:
        cur.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY")
        cur.execute("SET LOCAL statement_timeout = '10s'")
        cur.execute("""select version,checksum_sha256 from public.data_version
                       where dataset='network'""")
        current = cur.fetchall()
        cur.execute("select dataset,version from public.reference_bundle")
        print("bundle_versions", cur.fetchall())
        cur.execute("select dataset,version from public.data_version order by dataset")
        print("public_versions", cur.fetchall())
        print("pointer_versions", [r[0] for r in current], "pointer_match", current == [(version, digest)])
        cur.execute("""select checksum_sha256= %s and encode(sha256(data),'hex')= %s
                       from public.reference_bundle where dataset='network_rows_v1' and version=%s""",
                    (digest, digest, version))
        print("bundle_match", cur.fetchall() == [(True,)])
        cur.execute("""select schemaname,count(*),count(*) filter(where rowsecurity),
                       count(*) filter(where has_table_privilege('anon',format('%I.%I',schemaname,tablename),'SELECT')
                       or has_table_privilege('authenticated',format('%I.%I',schemaname,tablename),'SELECT'))
                       from pg_tables where schemaname in ('mm_ops','mm_reference') group by 1""")
        print("schema_tables_rls_readable", cur.fetchall())
        cur.execute("""select to_regprocedure('public.verified_offline_chunk(text,bigint,text,integer)') is not null,
                       to_regclass('mm_reference.offline_file') is not null""")
        print("rpc_and_table", cur.fetchone())
        if compare:
            compare_ops(cur, folder)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--bin", type=Path, help="Full PostgreSQL bin directory with pgcrypto and uuid-ossp")
    parser.add_argument("--local", action="store_true", help="Disposable cluster only")
    parser.add_argument("--verify-archive", type=Path, help="Trusted catalog_archive backup to restore locally")
    parser.add_argument("--inspect-live", action="store_true", help="Read-only TLS preflight")
    parser.add_argument("--compare-ops", action="store_true", help="Compare signed delivery with mm_ops, read only")
    args = parser.parse_args()
    if args.compare_ops and not args.inspect_live:
        parser.error("--compare-ops requires --inspect-live")
    rows = verified_set(args.folder, android_key())
    print("verified", rows[0][0], len(rows), "dry-run")
    if args.inspect_live:
        inspect_live(args.folder, rows[0][0], args.compare_ops)
    if args.bin:
        import catalog_archive
        catalog_archive.BIN = args.bin.resolve(strict=True)
    if args.verify_archive:
        from catalog_archive import verify
        verify(args.verify_archive)
    if args.local:
        from test_offline_delivery_local import check
        check(args.folder)


if __name__ == "__main__":
    main()
