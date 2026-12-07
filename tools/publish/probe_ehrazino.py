"""Checks that the database reaches Ehrazino, with an input the service refuses (a national code that is too short),
so nothing should be charged; prints only the HTTP status and the answer (no key, no personal data).

    python tools/publish/with_password.py probe_ehrazino.py
"""
from online_db import connect


def main() -> None:
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select extensions.http_set_curlopt('CURLOPT_TIMEOUT_MS', '20000')")
        cur.execute("""select r.status, r.content from extensions.http(('POST', 'https://ehrazino.com/api/v1/shahkar/',
                           array[extensions.http_header('Authorization', 'Bearer ' || public.kyc_secret('ehrazino_api_key'))],
                           'application/json', '{"nationalCode": "123", "mobile": "0912"}')::extensions.http_request) r""")
        status, content = cur.fetchone()
        print("status", status)
        print(content[:600])
        conn.rollback()


if __name__ == "__main__":
    main()
