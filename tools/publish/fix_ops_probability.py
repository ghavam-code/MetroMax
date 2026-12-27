"""Transactional probability migration. Old standalone live writes are disabled."""


def migrate(cur, rollback=False):
    """SQLite REAL and PostgreSQL float8 both preserve binary64 without decimal rounding."""
    cur.execute("set local extra_float_digits = 3")
    target = "text" if rollback else "double precision"
    for table in ("cell_station", "neighbor_station"):
        cur.execute("select data_type from information_schema.columns where table_schema='mm_ops' "
                    "and table_name=%s and column_name='p'", (table,))
        current, = cur.fetchone()
        if current == target:
            continue
        if current not in ("text", "double precision"):
            raise ValueError(f"Unexpected probability type in {table}")
        cur.execute(f"select 1 from mm_ops.{table} where p::float8 not between 0 and 1 limit 1")
        if cur.fetchone():
            raise ValueError(f"Invalid probability in {table}")
        cur.execute(f"alter table mm_ops.{table} alter column p type {target} using p::{target}")


if __name__ == "__main__":
    raise SystemExit("Use import_ops.py for a transactional preview. No changes made.")
