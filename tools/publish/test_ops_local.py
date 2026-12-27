"""Import mm_ops twice on a disposable local PostgreSQL and compare the network snapshot."""
from __future__ import annotations

from pathlib import Path
from tempfile import TemporaryDirectory

from import_ops import import_all, snapshot_network
from reference_catalog import FIELDS, collect, network


def main() -> None:
    import pgserver
    import psycopg

    version, parts = collect()
    local = network()[1]
    with TemporaryDirectory() as temp:
        server = pgserver.get_server(Path(temp))
        try:
            with psycopg.connect(server.get_uri()) as conn, conn.cursor() as cur:
                first = import_all(cur, version, parts)
                second = import_all(cur, version, parts)
                if first != second:
                    raise SystemExit(f"not idempotent {first} {second}")
                snap = snapshot_network(cur)
                def rows(table):
                    return [[("" if v is None else str(v)) for v in row] for row in table]
                bad = [name for name in FIELDS if rows(snap[name]["rows"]) != rows(local[name]["rows"])]
                conn.commit()
        finally:
            server.cleanup()
    print("ops", first, "mismatches", bad)
    if bad:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
