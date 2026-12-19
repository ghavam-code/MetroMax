"""Opt-in real PostgreSQL legacy-to-V4 migration fixture. Never accepts an external DSN."""
import os
import subprocess
import sys

import psycopg
from psycopg import ClientCursor

import account_concurrency as fixture

sys.path.insert(0, str(fixture.PUBLISH))
import apply_account_v4 as migration

LEGACY = "3734671"


def main():
    if os.environ.get("METROMAX_TEST_DSN"):
        raise SystemExit("This migration test requires a newly created temporary database")
    current = "\n".join((migration.HERE / n).read_text(encoding="utf-8") for n in migration.FILES)
    old = "\n".join(subprocess.check_output(
        ["git", "show", f"{LEGACY}:tools/publish/{name}"], cwd=fixture.ROOT
    ).decode("utf-8") for name in ("login_v3.sql", "otp_daily.sql", "login_flow.sql", "deliver_sms_smsir.sql"))
    sql = fixture.build_sql()
    assert sql.count(current) == 1
    sql = sql.replace(current, old).replace(
        "update metromax_private.account_budget set halted=false, halt_sms=false, halt_shahkar=false;", "")
    dsn, server = fixture.open_server()
    try:
        with psycopg.connect(dsn, autocommit=True, cursor_factory=ClientCursor) as db:
            db.execute(sql)
            uid = fixture.Harness(dsn).guest("migration-fixture")
            db.execute("insert into metromax_private.login_secret(uid,password_digest) values(%s,'fixture-digest')", (uid,))
            db.execute("insert into public.subscription values(%s,'welcome',now(),now()+interval '30 days')", (uid,))
            db.execute("insert into metromax_private.identity_welcome(national_code_hash) values(decode('01','hex'))")
            db.execute("""insert into metromax_private.otp_daily values
                (decode('01','hex'),metromax_private.otp_day(),1,2,3,clock_timestamp())""")
            db.execute("""insert into metromax_private.attempt(identity_key,kind,failures,cycle)
                values(decode('01','hex'),'password',3,2)""")
            before = db.execute("select to_jsonb(u) from public.app_user u where user_id=%s", (uid,)).fetchone()[0]
            for _ in range(2):
                with db.transaction(), db.cursor() as cur:
                    migration.apply(cur)
                    migration.verify(cur)
                after = db.execute("select to_jsonb(u)-'mobile_registered_at' from public.app_user u where user_id=%s", (uid,)).fetchone()[0]
                assert before == after
                assert db.execute("select password_digest from metromax_private.login_secret where uid=%s", (uid,)).fetchone()[0] == "fixture-digest"
                assert db.execute("select failures,cycle from metromax_private.attempt").fetchone() == (3, 2)
                assert db.execute("select count(*) from public.subscription where user_id=%s", (uid,)).fetchone() == (1,)
                assert db.execute("select count(*) from metromax_private.identity_welcome").fetchone() == (1,)
                assert db.execute("select success_count,failed_count,total_count from metromax_private.otp_daily").fetchone() == (1, 2, 3)
            db.execute("set role metromax_account_worker")
            try:
                db.execute("call metromax_private.run_account_job()")
                for sql in ("select * from metromax_private.account_job",
                            "select * from metromax_private.account_dispatch_claim",
                            "select public.kyc_secret('smsir_api_key')"):
                    try:
                        db.execute(sql)
                    except psycopg.errors.InsufficientPrivilege:
                        continue
                    raise AssertionError("Restricted executor can read private data")
            finally:
                db.execute("reset role")
        print("PASS legacy migration, repeated apply, account/password/attempt preservation and restricted worker ACL")
    finally:
        server.cleanup()


if __name__ == "__main__":
    main()
