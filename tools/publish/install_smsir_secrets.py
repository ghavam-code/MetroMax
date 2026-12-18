"""Validate the local sms.ir settings and optionally install them in Vault."""
import argparse
from pathlib import Path
import re

CONFIG = Path(__file__).resolve().parents[2] / "sms.ir.txt"


def read_smsir(path=CONFIG):
    """Reject ambiguous settings before opening a database connection."""
    settings = {}
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        match = re.fullmatch(r"\s*(api_key|template_id|parameter)\s*[:=]\s*(.*?)\s*", line)
        if not match:
            continue
        name, value = match.groups()
        if name in settings:
            raise ValueError("فیلد تکراری در تنظیمات پیامک.")
        settings[name] = value
    key = settings.get("api_key", "")
    if key == "PASTE_FULL_KEY_HERE" or not re.fullmatch(r"[!-~]+", key):
        raise ValueError("کلید Production را در sms.ir.txt تنظیم کنید.")
    if settings.get("template_id") != "413196" or settings.get("parameter") != "CODE":
        raise ValueError("تنظیمات قالب باید 413196 و CODE باشد.")
    return {"smsir_api_key": key, "smsir_template_id": settings["template_id"]}


def install(cur, wanted, write):
    """Only update the two sms.ir entries. Never display their values."""
    cur.execute("select name, id from vault.secrets where name = any(%s)", (list(wanted),))
    have = dict(cur.fetchall())
    for name, value in wanted.items():
        print(name, "به‌روزرسانی" if name in have else "ایجاد")
        if not write:
            continue
        if name in have:
            cur.execute("select vault.update_secret(%s, %s)", (have[name], value))
        else:
            cur.execute("select vault.create_secret(%s, %s)", (value, name))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--yes", action="store_true")
    args = parser.parse_args()
    try:
        wanted = read_smsir()
    except (OSError, UnicodeError):
        raise SystemExit("فایل sms.ir.txt در ریشهٔ مخزن موجود یا خوانا نیست.") from None
    except ValueError as error:
        raise SystemExit(str(error)) from None
    try:
        from online_db import connect
        with connect() as conn, conn.cursor() as cur:
            install(cur, wanted, args.yes)
    except Exception:
        raise SystemExit("عملیات Vault تأیید نشد. اتصال و مجوزها را بررسی کنید.") from None
    print("ذخیره شد." if args.yes else "بدون تغییر. برای ثبت از --yes استفاده کنید.")


if __name__ == "__main__":
    main()
