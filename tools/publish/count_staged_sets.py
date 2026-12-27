"""Count staged source/asset sets for the current local revision. Prints no secrets."""
from online_db import connect
from reference_catalog import collect, revision


def main():
    version, parts = collect()
    digest = revision(version, parts)
    with connect() as conn, conn.cursor() as cur:
        print("revision", digest)
        for name in sorted(n for n in parts if n.startswith("source/")):
            cur.execute(
                "select count(*) from mm_reference.records where revision=%s and name=%s",
                (digest, name),
            )
            print("source_rows", name, cur.fetchone()[0])
        cur.execute(
            "select name, octet_length(payload) from mm_reference.part where revision=%s and name like 'asset/%%' order by 1",
            (digest,),
        )
        for name, size in cur.fetchall():
            print("asset", name, size)
        cur.execute("select pg_database_size(current_database())")
        print("db_bytes", cur.fetchone()[0])
        cur.execute("select version, checksum_sha256, size_bytes from public.data_version where dataset='network'")
        print("public_network", cur.fetchone())


if __name__ == "__main__":
    main()
