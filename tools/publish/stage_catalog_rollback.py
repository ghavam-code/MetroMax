"""Apply the private catalog schema and one revision inside a transaction, then roll back. Never publishes."""

from online_db import connect
from reference_catalog import collect, revision, stage


def main():
    version, parts = collect()
    digest = revision(version, parts)
    with connect() as conn:
        conn.autocommit = False
        try:
            with conn.cursor() as cur:
                stage(cur, version, parts)
                cur.execute("select count(*) from mm_reference.part where revision=%s", (digest,))
                parts_n = cur.fetchone()[0]
                cur.execute("select count(*) from mm_reference.network_records where revision=%s and name='network/station'", (digest,))
                stations = cur.fetchone()[0]
                print("rollback_probe revision", digest, "parts", parts_n, "stations", stations)
        finally:
            conn.rollback()
        with conn.cursor() as cur:
            cur.execute("select to_regclass('mm_reference.revision')")
            print("after_rollback", cur.fetchone()[0])


if __name__ == "__main__":
    main()
