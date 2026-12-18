"""Check the installed adapter and credit endpoint without issuing a challenge."""
CHECK = """
select coalesce(btrim(public.kyc_secret('smsir_api_key')) ~ '^[!-~]+$'
                and btrim(public.kyc_secret('smsir_api_key')) <> 'PASTE_FULL_KEY_HERE', false),
       coalesce(public.kyc_secret('smsir_template_id') = '413196', false),
       coalesce(position('https://api.sms.ir/v1/send/verify' in
         pg_get_functiondef(to_regprocedure('metromax_private.deliver_sms(text,text)'))) > 0, false)
"""
# Keep the key and response inside PostgreSQL. Only return success flags.
CREDIT = """
with reply as materialized (
    select * from extensions.http((
        'GET','https://api.sms.ir/v1/credit',
        array[extensions.http_header('Accept','application/json'),
              extensions.http_header('x-api-key',btrim(public.kyc_secret('smsir_api_key')))],
        null,null
    )::extensions.http_request)
)
select status, case when status = 200 then
    coalesce((content::jsonb->>'status')::integer = 1,false) else false end from reply
"""


def probe(cur):
    cur.execute(CHECK)
    flags = cur.fetchone()
    for name, ok in zip(("کلید", "قالب در Vault", "تابع ارسال"), flags):
        print(name, "معتبر" if ok else "نیازمند بررسی")
    if not flags[0]:
        return False
    cur.execute("select extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS','20000')")
    cur.execute(CREDIT)
    status, ok = cur.fetchone()
    print("HTTP", status, "اتصال موفق" if ok else "اتصال تأیید نشد")
    return all(flags) and ok


def main():
    try:
        from online_db import connect
        with connect() as conn, conn.cursor() as cur:
            ok = probe(cur)
            conn.rollback()
    except Exception:
        raise SystemExit("بررسی اتصال یا پاسخ سرویس ناموفق بود.") from None
    if not ok:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
