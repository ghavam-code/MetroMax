"""Install only account V4 SQL. Defaults to a read-only production preflight."""
import argparse
from pathlib import Path
import re
import sys

HERE = Path(__file__).resolve().parent
FILES = ("login_v3.sql", "otp_daily.sql", "account_jobs.sql", "login_flow.sql",
         "provider_balance.sql", "deliver_sms_smsir.sql", "account_worker_role.sql")
REQUIRED = (
    "public.app_token_hash(text)", "public.valid_national_code(text)",
    "public.kyc_secret(text)", "public.shahkar_outcome(integer,jsonb)",
    "metromax_private.finish_verified_login(text,text,text)",
    "public.kyc_shahkar(text,text,text)", "public.is_administrator()",
    "public.setting_int(text,bigint)",
)
SECRETS = ("smsir_api_key", "smsir_template_id", "ehrazino_api_key",
           "kyc_hmac_key", "kyc_seal_key")


def preflight(cur):
    """Check prerequisites without reading passenger rows or revealing secrets."""
    cur.execute("select extname from pg_extension where extname in ('http','pgcrypto','supabase_vault')")
    if {r[0] for r in cur.fetchall()} != {"http", "pgcrypto", "supabase_vault"}:
        raise RuntimeError("required extensions missing")
    reference = "\n".join((HERE / name).read_text(encoding="utf-8")
                          for name in ("schema_v2.sql", "admin_access.sql"))
    for signature in REQUIRED:
        cur.execute("select prosrc from pg_proc where oid=to_regprocedure(%s)", (signature,))
        row = cur.fetchone()
        if not row:
            raise RuntimeError("required function missing: " + signature)
        if row[0].strip() not in reference:
            raise RuntimeError("required function differs: " + signature)
    cur.execute("""select count(*) from information_schema.columns
        where table_schema='public' and table_name='app_user'
          and column_name in ('token_hash','session_version','national_code_hash',
            'national_code_encrypted','mobile_hash','mobile_encrypted')""")
    if cur.fetchone()[0] != 6:
        raise RuntimeError("account columns missing")
    cur.execute("""select setting_id,name from public.base_setting
        where setting_id between 30 and 34""")
    expected = dict(enumerate(("otp_daily_failed", "otp_daily_total",
                              "otp_daily_budget", "otp_daily_device",
                              "otp_daily_mobile"), 30))
    if any(expected.get(key) != name for key, name in cur.fetchall()):
        raise RuntimeError("OTP setting ID collision")
    for name in SECRETS:
        cur.execute("""select coalesce(case when %s='smsir_template_id'
            then public.kyc_secret(%s)='413196'
            else length(btrim(public.kyc_secret(%s)))>0
              and btrim(public.kyc_secret(%s))<>'PASTE_FULL_KEY_HERE' end,false)""",
                    (name, name, name, name))
        if not cur.fetchone()[0]:
            raise RuntimeError("required vault entry invalid: " + name)
    cur.execute("select to_regprocedure('public.login_flow_v4(text,text,text,text,text,text,text,uuid,boolean)') is not null")
    return cur.fetchone()[0]


def apply(cur):
    """Execute the fixed manifest inside the caller's single transaction."""
    for filename in FILES:
        cur.execute((HERE / filename).read_text(encoding="utf-8"))
    cur.execute("update metromax_private.account_budget set halted=true")


def verify(cur):
    """Fail closed if a newer endpoint or its private worker has wrong permissions."""
    for signature in (
        "metromax_private.deliver_sms(text,text)",
        "metromax_private.run_account_job()",
        "metromax_private.run_scheduled_account_job()",
        "metromax_private.run_scheduled_balance_probe()",
        "metromax_private.probe_account_balances()",
        "metromax_private.worker_health()",
        "metromax_private.claim_account_job()",
        "metromax_private.finish_account_job(uuid)",
        "metromax_private.dispatch_account(metromax_private.account_job)",
        "metromax_private.reserve_account(text,text,public.app_user,bytea,bytea,uuid,jsonb)",
        "metromax_private.reserve_otp(bytea,bytea,text,text,boolean)",
        "public.kyc_shahkar(text,text,text)",
    ):
        for role in ("anon", "authenticated"):
            cur.execute("select has_function_privilege(%s,%s,'execute')", (role, signature))
            if cur.fetchone()[0]:
                raise RuntimeError("private operation is exposed")
    for signature in ("public.login_flow_v4(text,text,text,text,text,text,text,uuid,boolean)",
                      "public.account_status(text,uuid)"):
        cur.execute("select has_function_privilege('anon',%s,'execute')", (signature,))
        if not cur.fetchone()[0]:
            raise RuntimeError("public account endpoint missing")
    for relation in ("account_job", "login_secret", "challenge", "login_grant",
                     "provider_charge", "provider_monitor", "provider_daily_spend"):
        for role in ("anon", "authenticated"):
            cur.execute("select has_table_privilege(%s,%s,'SELECT')",
                        (role, "metromax_private." + relation))
            if cur.fetchone()[0]:
                raise RuntimeError("private account data is exposed")
    for relation in ("account_job", "account_dispatch_claim", "login_secret", "challenge"):
        cur.execute("select has_table_privilege('metromax_account_worker',%s,'SELECT')",
                    ("metromax_private." + relation,))
        if cur.fetchone()[0]:
            raise RuntimeError("worker can read private account data")
    cur.execute("select has_function_privilege('metromax_account_worker','public.kyc_secret(text)','execute')")
    if cur.fetchone()[0]:
        raise RuntimeError("worker can read Vault through kyc_secret")
    cur.execute("select halted from metromax_private.account_budget")
    if cur.fetchone() != (True,):
        raise RuntimeError("worker must remain halted")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--dry-run", action="store_true", help="read-only preflight")
    mode.add_argument("--yes", action="store_true", help="apply after explicit deployment authorization")
    args = parser.parse_args()
    from online_db import connect
    try:
        with connect() as db, db.cursor() as cur:
            if not args.yes:
                cur.execute("set transaction read only")
            installed = preflight(cur)
            print("Account V4 present:", installed)
            print("Migration manifest:", ", ".join(FILES))
            if args.yes:
                cur.execute("set local lock_timeout='5s'")
                apply(cur)
                verify(cur)
            else:
                db.rollback()
        print("Applied, halted" if args.yes else "Read-only preflight passed")
    except Exception as error:
        # PostgreSQL diagnostics may contain sensitive SQL values.
        state = getattr(error, "sqlstate", "") or ""
        print("Account migration failed:", type(error).__name__,
              state if re.fullmatch(r"[A-Z0-9]{5}", state) else "", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
