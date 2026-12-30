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
        # Production app_caller raises session_ended. The local stub returns null.
        import psycopg
        try:
            with cur.connection.transaction():
                require(fetch("invalid", version, rows[0][1]) is None, "Invalid token accepted")
        except psycopg.errors.RaiseException as error:
            if error.diag.message_primary != "session_ended":
                raise
        for offset in (-1, 1, 16777216):
            require(fetch(token, version, rows[0][1], offset) is None, "Unexpected offset accepted")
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


def release_transaction(db, folder, archive_digest, approval=None):
    """Bind an activation to the reviewed archive, private state, signed files and current public pointer."""
    import secrets
    from reference_catalog import collect, stage
    from ops_sync import synchronize
    from ops_snapshot import snapshot
    from upgrade_ops import check

    version, parts = collect()
    cur = db.cursor()
    cur.execute("set transaction isolation level repeatable read")
    cur.execute("set local lock_timeout='5s'")
    old, previous, _ = snapshot(cur)
    before = json.loads(previous["network/meta"])
    after = json.loads(parts["network/meta"])
    print("versions", old, version, flush=True)
    require(before["columns"] == after["columns"] and
            {k:v for k,v in before["rows"] if k != "data_version"} ==
            {k:v for k,v in after["rows"] if k != "data_version"}, "Unexpected metadata edits")
    require(old < version, "Generation is not newer")
    for key in parts:
        if key.startswith("network/") and key != "network/meta":
            require(parts[key] == previous[key], "Unexpected network change " + key)
    plan = synchronize(cur, version, parts, bootstrap=False)
    changed = {k: v for k,v in plan["changes"].items() if any(n for f,n in v.items() if f != "unchanged")}
    print("review", json.dumps(changed), flush=True)
    require(not plan["disable"], "Unexpected transfer rejection")
    pointer = "select version from public.data_version where dataset='network'"
    public = cur.execute(pointer).fetchone()[0]
    require(public < version, "Network already exposed")
    require(cur.execute("select max(version) from public.reference_bundle where dataset='network_rows_v1'").fetchone()[0]
            == public, "Unexpected active bundle")
    bundle_hash = hashlib.sha256((folder / "index.json").read_bytes()).hexdigest()
    digest = hashlib.sha256(f"{plan['plan']}|{archive_digest}|{public}|{bundle_hash}".encode()).hexdigest()
    print("review_digest", digest, flush=True)
    require(approval is None or approval == digest, "Stale deployment approval")
    db.rollback()
    cur.execute("set transaction isolation level repeatable read")
    cur.execute("set local lock_timeout='5s'")
    require(cur.execute(pointer + " for update").fetchone()[0] == public, "Public pointer changed")
    require(cur.execute("select to_regclass('mm_reference.offline_file'), "
                        "to_regprocedure('public.verified_offline_chunk(text,bigint,text,integer)')").fetchone()
            == (None,None), "Delivery schema already exists, review before upgrading")
    synchronize(cur, version, parts, plan["plan"], bootstrap=False)
    actual, rebuilt, _ = check(cur)
    stage(cur, actual, rebuilt, bootstrap=False)
    compare_ops(cur, folder)
    payload = (folder / "network_rows_v1.gz").read_bytes()
    item = json.loads((folder / "index.json").read_text())["network_rows_v1"]
    minimum = int(item["header"].split("|")[-1])
    require(hashlib.sha256((folder / "index.json").read_bytes()).hexdigest() == bundle_hash, "Changed package")
    token = cur.execute("select public.app_register(%s,%s)->>'token'", (secrets.token_hex(16),minimum)).fetchone()[0]
    require(bool(token), "No test guest")
    # Dedicated guest, never a device or token taken from an existing account.
    def available(build):
        return cur.execute("select public.verified_reference(%s,0,%s)->>'version'", (token,build)).fetchone()[0]
    prior = available(minimum-1)
    cur.execute("insert into public.reference_bundle(dataset,version,data,checksum_sha256,signature,min_app_version) "
                "values ('network_rows_v1',%s,%s,%s,%s,%s)",
                (version,payload,hashlib.sha256(payload).hexdigest(),item["signature"],minimum))
    migration(cur, folder, token)
    require(available(minimum-1) == prior and available(minimum) == str(version) and
            available(169) == str(version), "Client compatibility")
    require(prior == str(public), "Prior network unavailable")
    cur.execute("update public.data_version set version=%s,checksum_sha256=%s,size_bytes=%s,"
                "min_app_version=%s,updated_at=now() where dataset='network' and version=%s",
                (version,hashlib.sha256(payload).hexdigest(),len(payload),minimum,public))
    require(cur.rowcount == 1 and cur.execute(pointer).fetchone()[0] == version, "Pointer update failed")
    print("delivery checks passed", minimum, "previous", prior, flush=True)
    if approval is None:
        db.rollback()
    else:
        db.commit()
        print("committed", version, flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--bin", type=Path, help="Full PostgreSQL bin directory with pgcrypto and uuid-ossp")
    parser.add_argument("--local", action="store_true", help="Disposable cluster only")
    parser.add_argument("--verify-archive", type=Path, help="Trusted catalog_archive backup to restore locally")
    parser.add_argument("--inspect-live", action="store_true", help="Read-only TLS preflight")
    parser.add_argument("--compare-ops", action="store_true", help="Compare signed delivery with mm_ops, read only")
    parser.add_argument("--rehearse-release", action="store_true", help="Only inside --verify-archive")
    parser.add_argument("--apply-reviewed", metavar="REVIEW_DIGEST", help="Authorized transaction only")
    args = parser.parse_args()
    if args.apply_reviewed and (not args.verify_archive or args.local or args.inspect_live or args.rehearse_release):
        parser.error("Pass the reviewed backup with --verify-archive only")
    if args.rehearse_release and (not args.verify_archive or args.inspect_live):
        parser.error("Use a local archive only")
    if args.compare_ops and not args.inspect_live:
        parser.error("--compare-ops requires --inspect-live")
    rows = verified_set(args.folder, android_key())
    print("verified", rows[0][0], len(rows), "reviewed" if args.apply_reviewed else "dry-run")
    if args.inspect_live:
        inspect_live(args.folder, rows[0][0], args.compare_ops)
    if args.bin:
        import catalog_archive
        catalog_archive.BIN = args.bin.resolve(strict=True)
    if args.apply_reviewed:
        from upgrade_ops import verified
        from online_db import connect
        from catalog_archive import inventory, checksum
        manifest = verified(args.verify_archive)
        with connect() as db:
            private = {k:v for k,v in manifest["tables"].items() if k.startswith(("mm_ops.", "mm_reference."))}
            require(db.info.server_version == manifest["version"] and
                    inventory(db, ["mm_ops", "mm_reference"]) == private, "Archive no longer current")
            db.rollback()
            release_transaction(db, args.folder, checksum(args.verify_archive / "archive.json"), args.apply_reviewed)
    elif args.verify_archive:
        from catalog_archive import verify, checksum
        def rehearse(db):
            release_transaction(db, args.folder, checksum(args.verify_archive / "archive.json"))
        callback = rehearse if args.rehearse_release else None
        verify(args.verify_archive, local_check=callback)
    if args.local:
        from test_offline_delivery_local import check
        check(args.folder)


if __name__ == "__main__":
    main()
