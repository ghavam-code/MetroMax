"""Poll one private account job. Refuses a hosted database unless the owner passes --allow-remote.

The procedure commits internally, so it must run at the top of a session with autocommit,
never inside a public RPC. This file does not start itself and does not read the project password.
"""
import argparse
import os
import sys


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--once", action="store_true")
    parser.add_argument("--allow-remote", action="store_true")
    args = parser.parse_args()
    dsn = os.environ.get("METROMAX_WORKER_DSN", "")
    if not args.once or not dsn:
        print("عامل اجرا نشد. برای یک دور محلی، METROMAX_WORKER_DSN و --once لازم است.")
        return
    if not args.allow_remote and any(host in dsn for host in ("supabase.co", "supabase.com", "pooler.supabase")):
        raise SystemExit("میزبان میزبانی‌شده رد شد. فعال‌سازی روی سرور واقعی مجوز جدا می‌خواهد.")
    import psycopg
    with psycopg.connect(dsn, autocommit=True) as conn, conn.cursor() as cur:
        cur.execute("call metromax_private.run_account_job()")
    print("یک دور تمام شد.")


if __name__ == "__main__":
    sys.exit(main())
