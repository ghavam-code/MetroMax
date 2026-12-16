"""Checks that the database reaches Asanak with the Vault credentials (credit and template list).
Prints only HTTP status and a short safe summary — never username, password or full bodies.

    python tools/publish/with_password.py probe_asanak.py
"""
from online_db import connect


def _probe(cur, path: str) -> None:
    cur.execute(
        """
        select r.status,
               left(coalesce(r.content, ''), 80) as head,
               case when left(ltrim(coalesce(r.content, '')), 1) in ('{', '[')
                    then r.content::jsonb->'meta'->>'status' end as meta
        from extensions.http((
            'POST', %s,
            array[extensions.http_header('Accept', 'application/json')],
            'application/json',
            jsonb_build_object(
                'username', public.kyc_secret('asanak_username'),
                'password', public.kyc_secret('asanak_password')
            )::text
        )::extensions.http_request) r
        """,
        (f"https://api.asanak.ir/webservice/v2rest/{path}",),
    )
    status, head, meta = cur.fetchone()
    if "cdn-cgi" in (head or "") or (head or "").lstrip().startswith("<!"):
        kind = "cloudflare-block"
    elif (head or "").lstrip()[:1] in "{[":
        kind = "json"
    else:
        kind = "non-json"
    print(path, "http", status, "meta", meta, "body", kind)


def main() -> None:
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS', '20000')")
        _probe(cur, "getcredit")
        _probe(cur, "templatelist")
        cur.execute("""
            select
                public.kyc_secret('asanak_username') is not null as has_user,
                public.kyc_secret('asanak_password') is not null as has_pass,
                public.kyc_secret('asanak_template_id') as template_id,
                position('api.asanak.ir' in pg_get_functiondef('metromax_private.deliver_sms(text,text)'::regprocedure)) > 0
                    as deliver_uses_api_host
        """)
        has_user, has_pass, tid, api_host = cur.fetchone()
        print("vault", "user", has_user, "pass", has_pass, "template_id", tid)
        print("deliver_sms api.asanak.ir", api_host)
        conn.rollback()


if __name__ == "__main__":
    main()
