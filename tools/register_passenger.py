"""Owner-only registration. Run python tools/register_passenger.py in a private terminal."""
import getpass
import os
import re
import secrets
import sys
import warnings

import psycopg

from publish import online_db, with_password


def identity(national, mobile):
    """Keep leading zeros and accept both Persian and Latin decimal digits."""
    national, mobile = (
        "".join(str(int(c)) if c.isdecimal() else c for c in value.strip())
        for value in (national, mobile)
    )
    if not re.fullmatch(r"[0-9]{10}", national) or len(set(national)) == 1:
        raise ValueError("کد ملی معتبر نیست.")
    remainder = sum(int(c) * (10 - i) for i, c in enumerate(national[:9])) % 11
    if int(national[-1]) != (remainder if remainder < 2 else 11 - remainder):
        raise ValueError("رقم کنترل کد ملی درست نیست.")
    if not re.fullmatch(r"09[0-9]{9}", mobile):
        raise ValueError("شماره موبایل باید ۱۱ رقم و با ۰۹ شروع شود.")
    return national, mobile


def credential(value):
    """Match the app's character minimum and bcrypt byte limit without trimming a secret."""
    if value == "":
        return secrets.token_hex(14)
    if len(value) < 12 or value.isspace() or "\0" in value or len(value.encode()) > 72:
        raise ValueError("رمز باید حداقل ۱۲ نویسه و حداکثر ۷۲ بایت باشد.")
    return value


def register(db, national, mobile, password):
    """Use a manual attestation only. A real device replaces the placeholder at first login."""
    national, mobile = identity(national, mobile)
    if not password:
        raise ValueError("رمز تعیین نشده است.")
    credential(password)
    invite = "".join(secrets.choice("ABCDEFGHJKMNPQRSTUVWXYZ23456789") for _ in range(6))
    row = db.execute("""
        with keys as (
            select nullif(public.kyc_secret('kyc_hmac_key'),'') as h,
                   nullif(public.kyc_secret('kyc_seal_key'),'') as seal
        )
        insert into public.app_user(device_id,app_id,token_hash,kyc_level,invite_code,
            national_code_hash,mobile_hash,national_code_encrypted,mobile_encrypted)
        select %s,'ir.metromax',extensions.gen_random_bytes(32),1,%s,
            extensions.hmac(%s,h,'sha256'),extensions.hmac(%s,h,'sha256'),
            extensions.pgp_sym_encrypt(%s,seal),extensions.pgp_sym_encrypt(%s,seal)
        from keys where h is not null and seal is not null and public.valid_national_code(%s)
        returning user_id
    """, ("unbound-" + secrets.token_hex(16), invite, national, mobile, national, mobile, national)).fetchone()
    if not row:
        raise ValueError("هویت یا تنظیمات رمزنگاری سرور معتبر نیست.")
    uid = row[0]
    db.execute("""
        insert into metromax_private.login_secret(uid,password_digest,owner_confirmed_at)
        values (%s,extensions.crypt(%s,extensions.gen_salt('bf',12)),clock_timestamp())
    """, (uid, password))
    db.execute("select public.grant_welcome(%s)", (uid,))
    end = db.execute("""
        select max(ends_at) at time zone 'Asia/Tehran' from public.subscription
        where user_id=%s and source='welcome'
    """, (uid,)).fetchone()[0]
    return uid, end


def main():
    """Print the requested credentials only to an interactive console after commit."""
    if not sys.stdin.isatty() or not sys.stdout.isatty():
        sys.exit("برای جلوگیری از ثبت رمز در لاگ، فرمان را در ترمینال تعاملی اجرا کنید.")
    try:
        national, mobile = identity(input("کد ملی: "), input("موبایل: "))
        with warnings.catch_warnings():
            warnings.simplefilter("error", getpass.GetPassWarning)
            password = credential(getpass.getpass("رمز عبور (برای تولید خودکار خالی بگذارید): "))
        if input("تأیید دستی مالک بدون استعلام شاهکار را ثبت کنم؟ [y/N] ").strip().lower() != "y":
            return
        if not os.environ.get("ONLINE_DB_PASSWORD") and not os.environ.get("SUPABASE_PASSWORD"):
            secret = with_password.password()
            os.environ["ONLINE_DB_PASSWORD"] = secret
            os.environ["SUPABASE_PASSWORD"] = secret
        with online_db.connect() as db:
            uid, end = register(db, national, mobile, password)
    except psycopg.errors.UniqueViolation:
        sys.exit("کد ملی، موبایل یا کد دعوت تکراری است. حساب موجود تغییر نکرد.")
    except psycopg.Error as error:
        sys.exit(f"ثبت تأیید نشد ({error.sqlstate or 'connection'}). پیش از تکرار، وضعیت حساب را بررسی کنید.")
    except ValueError as error:
        sys.exit(str(error))
    except (EOFError, KeyboardInterrupt, getpass.GetPassWarning):
        sys.exit("عملیات متوقف شد.")
    print(f"شناسه حساب: {uid}\nکد ملی: {national}\nرمز: {password}")
    print(f"پایان هدیه به وقت تهران: {end}" if end else "هدیه جدید تعلق نگرفت.")


if __name__ == "__main__":
    main()
