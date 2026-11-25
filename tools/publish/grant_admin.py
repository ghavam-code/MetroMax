"""Grants read access to an existing Supabase Auth user; password only from SUPABASE_PASSWORD.

    python tools/publish/grant_admin.py --email someone@example.com
    python tools/publish/grant_admin.py --list
    python tools/publish/grant_admin.py --sql  # prints admin_access.sql without connecting
"""
import argparse
from pathlib import Path

SQL_PATH = Path(__file__).with_name("admin_access.sql")


def main(argv=None):
    """Find accounts by email and add membership by UUID, leaving existing grants unchanged."""
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument("--email", help="email of an existing Supabase Auth user")
    action.add_argument("--list", action="store_true", help="list administrators")
    action.add_argument("--sql", action="store_true", help="print the access SQL without connecting")
    args = parser.parse_args(argv)
    if args.sql:
        print(SQL_PATH.read_text(encoding="utf-8"), end="")
        return

    from online_db import connect
    with connect() as conn:
        with conn.transaction():
            with conn.cursor() as cur:
                if args.list:
                    cur.execute("select user_id, email, added_at from public.administrators order by email, user_id")
                    rows = cur.fetchall()
                else:
                    cur.execute("select id, email from auth.users where lower(email) = lower(%s)", (args.email,))
                    users = cur.fetchall()
                    if not users:
                        parser.exit(1, "User not found. The owner must first create the user in the Supabase dashboard "
                                    "-> Authentication -> Users -> Add user.\n")
                    if len(users) != 1:
                        parser.exit(1, "Multiple Auth users match this email; resolve the duplicate accounts first.\n")
                    user_id, email = users[0]
                    cur.execute("insert into public.administrators (user_id, email) values (%s, %s) "
                                "on conflict (user_id) do nothing returning user_id", (user_id, email))
                    added = cur.fetchone() is not None
                    cur.execute("select user_id, email, added_at from public.administrators where user_id = %s", (user_id,))
                    rows = cur.fetchall()
    if not args.list:
        print("Administrator added:" if added else "Already an administrator:")
    print("user_id\temail\tadded_at")
    for row in rows:
        print("\t".join(str(value) for value in row))


if __name__ == "__main__":
    main()
