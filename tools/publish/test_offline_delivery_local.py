"""Exercise the proposed RPC only in an empty disposable PostgreSQL cluster."""
import base64
from pathlib import Path
from tempfile import TemporaryDirectory

import pgserver
import psycopg


def check(folder_to_test=None):
    with TemporaryDirectory() as folder:
        server = pgserver.get_server(Path(folder))
        try:
            with psycopg.connect(server.get_uri(), autocommit=True) as db:
                db.execute("""
                    create role anon; create role authenticated;
                    create schema mm_reference;
                    create table public.app_user(user_id int, status text);
                    create function public.app_caller(text) returns public.app_user language sql as
                    $$select 1, 'active'::text where $1='test'$$;
                    create table public.reference_bundle(dataset text, version bigint);
                """)
                if folder_to_test:
                    from offline_deploy import migration
                    from offline_files import android_key, verified_set
                    import hashlib
                    rows = verified_set(folder_to_test, android_key())
                    payload = (folder_to_test / "network_rows_v1.gz").read_bytes()
                    db.execute("alter table public.reference_bundle add data bytea, add checksum_sha256 text")
                    db.execute("create table public.data_version(dataset text, version bigint, checksum_sha256 text)")
                    db.execute("insert into public.data_version values ('network_rows_v1', 42, 'unchanged')")
                    db.execute("insert into public.reference_bundle values ('network_rows_v1', %s, %s, %s)",
                               (rows[0][0], payload, hashlib.sha256(payload).hexdigest()))
                    # Exercise the same archive boundary as deployment without retaining synthetic backups.
                    import catalog_archive
                    from unittest.mock import patch
                    db.execute("create schema mm_ops; create table mm_ops.sample(id bigint primary key)")
                    db.execute("insert into mm_ops.sample values (1)")
                    db.execute("create schema metromax_private; create table mm_reference.sample(id int)")
                    with TemporaryDirectory() as temp, patch.object(catalog_archive, "ROOT", Path(temp)):
                        with psycopg.connect(server.get_uri()) as source:
                            backup = catalog_archive.archive(source)
                        catalog_archive.verify(backup)
                    with db.transaction(force_rollback=True), db.cursor() as cur:
                        migration(cur, folder_to_test, "test")
                        migration(cur, folder_to_test, "test")
                    assert not db.execute("select to_regclass('mm_reference.offline_file')").fetchone()[0]
                    db.execute("delete from public.reference_bundle")
                    print("Signed staging, repeat and rollback passed")
                db.execute(Path(__file__).with_name("offline_delivery.sql").read_text())
                data = bytes(range(256)) * 4096 + b'end'
                db.execute("insert into mm_reference.offline_file values (1,'one',%s)", (data,))
                def fetch(offset=0, token='test'):
                    return db.execute("select public.verified_offline_chunk(%s,1,'one',%s)",
                                      (token, offset)).fetchone()[0]
                db.execute("insert into public.reference_bundle values ('network_rows_v1',1)")
                assert fetch() is None
                db.execute("insert into mm_reference.offline_file select 1,n::text,'x' from generate_series(1,15) n")
                db.execute("set role anon")
                assert fetch(token='invalid') is None
                assert fetch(-1) is None and fetch(1) is None and fetch(2097152) is None
                chunks = [fetch(), fetch(1048576)]
                assert all(c['size'] == len(data) for c in chunks)
                assert b''.join(base64.b64decode(c['data']) for c in chunks) == data
                db.execute("reset role")
                db.execute("delete from public.reference_bundle")
                assert fetch() is None
                print("Local delivery checks passed")
        finally:
            server.cleanup()


if __name__ == "__main__":
    check()
