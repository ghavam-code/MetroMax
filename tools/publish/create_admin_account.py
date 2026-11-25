"""Creates (or resets) the owner's own administrator account for the admin edition's automatic sign-in.

It adds an Auth user with a random password, makes it an administrator (public.administrators) and writes the e-mail and
password to android/admin-credentials.properties (excluded from git), which the admin build bakes into its BuildConfig.
Run it again to rotate the password; rebuild the admin APK afterwards. The password is never printed.

    set SUPABASE_PASSWORD=...        (the database password, from database-connection.txt)
    python tools/publish/create_admin_account.py            # shows what it would do, changes nothing
    python tools/publish/create_admin_account.py --yes      # does it
"""
import secrets
import sys
from pathlib import Path

EMAIL = "admin@metromax.invalid"   # never receives mail: the account is only a database identity
CREDENTIALS = Path(__file__).resolve().parents[2] / "android" / "admin-credentials.properties"


def main():
    if "--yes" not in sys.argv:
        print(f"would create or reset the Auth user {EMAIL}, grant it administrator access and write {CREDENTIALS}")
        print("re-run with --yes to do it")
        return
    from online_db import connect
    password = secrets.token_urlsafe(24)
    with connect() as conn:
        with conn.transaction():
            with conn.cursor() as cur:
                cur.execute("delete from auth.users where email = %s", (EMAIL,))
                cur.execute("select gen_random_uuid()")
                user_id = cur.fetchone()[0]
                cur.execute(
                    """insert into auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at,
                           raw_app_meta_data, raw_user_meta_data, created_at, updated_at, confirmation_token, recovery_token,
                           email_change_token_new, email_change)
                       values ('00000000-0000-0000-0000-000000000000', %s, 'authenticated', 'authenticated', %s,
                           extensions.crypt(%s, extensions.gen_salt('bf')), now(),
                           '{"provider":"email","providers":["email"]}', '{}', now(), now(), '', '', '', '')""",
                    (user_id, EMAIL, password))
                cur.execute(
                    """insert into auth.identities (id, user_id, provider_id, identity_data, provider, last_sign_in_at, created_at, updated_at)
                       values (gen_random_uuid(), %s, %s, jsonb_build_object('sub', %s::text, 'email', %s::text), 'email', now(), now(), now())""",
                    (user_id, str(user_id), str(user_id), EMAIL))
                cur.execute("insert into public.administrators (user_id, email) values (%s, %s)", (user_id, EMAIL))
    CREDENTIALS.write_text(f"email={EMAIL}\npassword={password}\n", encoding="utf-8")
    print(f"administrator {EMAIL} ready; credentials written to {CREDENTIALS} (not in git). Rebuild the admin APK.")


if __name__ == "__main__":
    main()
