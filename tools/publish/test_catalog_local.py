"""Integration check in a disposable local PostgreSQL only. Requires pgserver and psycopg."""

import json
from pathlib import Path
from tempfile import TemporaryDirectory

from publish_reference import publish
from reference_catalog import collect, mobile, network, read_revision, stage


def main():
    import pgserver
    import psycopg

    version, parts = collect()
    expected = mobile(*network())
    with TemporaryDirectory() as temp:
        server = pgserver.get_server(Path(temp))
        try:
            with psycopg.connect(server.get_uri()) as conn, conn.cursor() as c:
                c.execute("create role anon; create role authenticated")
                digest = stage(c, version, parts)
                assert stage(c, version, parts) == digest
                assert read_revision(c, digest) == (version, expected)
                c.execute("select count(*) from mm_reference.part")
                assert c.fetchone()[0] == len(parts)
                c.execute("select name,count(*) from mm_reference.records group by name")
                assert dict(c.fetchall()) == {
                    k: len(json.loads(v)) for k, v in parts.items() if k.startswith("source/")
                }
                c.execute(
                    "select count(*) from mm_reference.network_records where name='network/station' and fields ? 'name_fa'"
                )
                assert c.fetchone()[0] == len(json.loads(parts["network/station"])["rows"])
                for role in ("anon", "authenticated"):
                    c.execute("select has_schema_privilege(%s,'mm_reference','usage')", (role,))
                    assert not c.fetchone()[0]
                c.execute("""create table public.data_version(dataset text primary key, version bigint,
                           checksum_sha256 text, size_bytes int,min_app_version int,updated_at timestamptz);
                           insert into public.data_version(dataset,version) values ('network',1);
                           create table public.reference_bundle(dataset text,version bigint,data bytea,
                           checksum_sha256 text,signature text,min_app_version int,primary key(dataset,version))""")
                publish(c, version, expected, 162, "fixture")
                try:
                    publish(c, version, expected, 162, "fixture")
                except ValueError:
                    pass
                else:
                    raise AssertionError("Replayed version")
                c.execute("delete from mm_reference.part where name='source/poi'")
                try:
                    read_revision(c, digest)
                except ValueError:
                    pass
                else:
                    raise AssertionError("Incomplete revision")
                print("Verified local PostgreSQL", digest, len(parts), len(expected))
        finally:
            server.cleanup()


if __name__ == "__main__":
    main()
