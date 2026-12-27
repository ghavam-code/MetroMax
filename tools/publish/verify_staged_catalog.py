"""Read back the private revision and compare hashes with the local catalog. Prints no secrets."""

from online_db import connect
from reference_catalog import collect, mobile, network, read_revision, revision, sha


def main():
    version, parts = collect()
    digest = revision(version, parts)
    expected = mobile(*network())
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select digest, data_version from mm_reference.revision order by created_at")
        revisions = cur.fetchall()
        print("revisions", len(revisions))
        for item in revisions:
            print("revision", item[0], "data_version", item[1])
        cur.execute("select name, sha256, octet_length(payload) from mm_reference.part where revision=%s order by name", (digest,))
        rows = cur.fetchall()
        print("parts", len(rows))
        mismatch = 0
        for name, digest_hex, size in rows:
            local = parts.get(name)
            ok = local is not None and sha(local) == digest_hex and len(local) == size
            if not ok:
                mismatch += 1
                print("mismatch", name)
            else:
                print("part", name, "bytes", size, "sha_ok", True)
        remote_version, remote_bundle = read_revision(cur, digest)
        print("read_revision", remote_version, "bundle_bytes", len(remote_bundle), "sha", sha(remote_bundle))
        print("local_bundle_sha", sha(expected), "match", remote_bundle == expected)
        print("part_mismatches", mismatch)
        cur.execute("select version, checksum_sha256, size_bytes from public.data_version where dataset='network'")
        print("public_network", cur.fetchone())
        cur.execute("select version, checksum_sha256 from public.reference_bundle")
        print("public_bundle", cur.fetchone())
        cur.execute("select has_schema_privilege('anon','mm_reference','usage'), has_schema_privilege('authenticated','mm_reference','usage')")
        print("anon_auth_usage", cur.fetchone())
        cur.execute("select relname, relrowsecurity from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='mm_reference' and c.relkind='r' order by 1")
        print("rls", cur.fetchall())
        cur.execute("select count(*) from mm_reference.records where revision=%s and name='source/poi'", (digest,))
        print("source_poi_rows", cur.fetchone()[0])
        cur.execute(
            "select count(*) from mm_reference.network_records where revision=%s and name='network/station'",
            (digest,),
        )
        print("network_station_rows", cur.fetchone()[0])
        for name in sorted(n for n in parts if n.startswith("network/")):
            cur.execute(
                "select count(*) from mm_reference.network_records where revision=%s and name=%s",
                (digest, name),
            )
            print("network_rows", name, cur.fetchone()[0])


if __name__ == "__main__":
    main()
