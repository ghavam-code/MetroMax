"""Applies administrator read access in one transaction; previews SQL without connecting by default.

    python tools/publish/apply_admin_access.py
    python tools/publish/apply_admin_access.py --yes  # password only from SUPABASE_PASSWORD
"""
import argparse
from pathlib import Path

SQL_PATH = Path(__file__).with_name("admin_access.sql")


def main(argv=None):
    """Require an explicit --yes before connecting, so inspecting the SQL cannot change the database."""
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--yes", action="store_true", help="apply the SQL in one transaction")
    args = parser.parse_args(argv)
    sql = SQL_PATH.read_text(encoding="utf-8")
    if not args.yes:
        print(sql, end="")
        return

    from online_db import connect
    with connect() as conn:
        with conn.transaction():
            with conn.cursor() as cur:
                cur.execute(sql)
    print("Administrator access applied in one transaction.")


if __name__ == "__main__":
    main()
