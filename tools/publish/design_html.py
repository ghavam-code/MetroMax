"""Writes docs/database-design.html: the owner's offline, self-contained Persian page of data design v2 (the font is
embedded, nothing is fetched). Tables and columns are read from schema_v2.sql and named from schema_v2_names.py, so
the page always matches what is on the server.

    python tools/publish/design_html.py
"""
import base64
import html
import re
from pathlib import Path

from schema_v2_names import COLUMNS, TABLES

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
OUT = REPO / "docs/database-design.html"
FONTS = REPO / "android/app/src/main/res/font"

ONLINE, PHONE_FIRST, REFERENCE, SEND = "فقط آنلاین", "اول گوشی، بعد سرور", "مرجع سرور، کپی روی گوشی", "فقط ارسال"
GROUPS = [
    ("کاربران و احراز هویت", ONLINE, ["app_user", "user_document", "invite", "registration_log", "welcome_given", "kyc_attempt"]),
    ("اشتراک", ONLINE, ["subscription_plan", "subscription", "points_spend", "pro_freeze_day"]),
    ("کیف پول و پرداخت", ONLINE, ["wallet", "wallet_contact", "limit_rule", "wallet_transaction", "ledger_entry", "payment",
                                   "bank_account", "settlement"]),
    ("فروشگاه و دست‌فروش", ONLINE, ["seller", "shop_detail", "vendor_detail", "vendor_line", "vendor_station", "product",
                                     "seller_review", "place_report"]),
    ("گفتگو و بازی", ONLINE, ["chat_room", "chat_message", "chat_report", "user_block", "user_ban", "banned_word",
                              "quiz_question", "game_session", "game_round", "game_answer", "room_duel"]),
    ("سفر، امتیاز، مدال و ماموریت", PHONE_FIRST, ["ride", "ride_visit", "point_entry", "user_medal", "user_mission",
                                                   "favourite_trip"]),
    ("رقابت و جایزه", ONLINE, ["competition", "prize", "winner"]),
    ("مرجع: تعریف‌ها و تنظیمات", REFERENCE, ["base_setting", "all_section_isactive_subscription_account",
                                             "data_version", "app_release", "announcement", "point_rule",
                                             "rank_def", "mission_def", "subscription_plan", "reference_bundle"]),
    ("مرجع: مترو و محتوا", REFERENCE, ["city", "station_facility", "place", "station_story", "holiday", "service_notice"]),
    ("مدیریت", ONLINE, ["admin_role", "admin_role_member", "role_permission", "audit_log", "notification"]),
    ("فقط ارسال", SEND, ["feedback", "feedback_photo", "crash_report"]),
]
EXISTING = [
    ("metro_lines", "خط‌ها (مترو و BRT)"), ("stations", "ایستگاه‌ها"), ("line_directions", "جهت‌های هر خط"),
    ("direction_stops", "ایستگاه‌های هر جهت"), ("track_points", "مسیر خط روی نقشه"), ("map_track_bends", "خم‌های نقشهٔ شماتیک"),
    ("timetable_patterns", "الگوهای برنامهٔ حرکت"), ("timetable_pattern_stops", "ایستگاه‌های هر الگو"),
    ("timetable_trips", "قطارهای برنامه"), ("line_timings", "فاصلهٔ قطارها"), ("signal_station_map", "آنتن‌های ایستگاه (فقط مدیر)"),
    ("neighbour_signal_station_map", "آنتن‌های همسایه (فقط مدیر)"), ("phone_uploads", "فایل‌های ارسالی نسخهٔ ادمین"),
    ("administrators", "مدیران"),
]
RULES = [
    ("دسته‌های داده", [
        "<b>فقط آنلاین:</b> روی گوشی ذخیره نمی‌شود و فقط با اینترنت دیده می‌شود (کیف پول، فروشگاه، گفتگو، احراز هویت، رتبه‌بندی).",
        "<b>اول گوشی، بعد سرور:</b> گوشی فوراً ثبت و نمایش می‌دهد («در انتظار تأیید») و رویداد را در صف ارسال می‌گذارد؛ سرور امتیاز، مدال و ماموریت را حساب می‌کند و عدد قطعی مال سرور است.",
        "<b>مرجع:</b> منبع سرور است و گوشی کپی دارد؛ هر ۲۴ ساعت نسخهٔ هر مجموعه مقایسه و فقط تغییرکرده گرفته می‌شود.",
        "<b>فقط روی گوشی:</b> تنظیمات ظاهر و هشدار، شهر، پین‌ها، ثبت لحظه‌ای ردیابی.",
        "<b>فقط ارسال:</b> انتقادها، گزارش خطا و فایل‌های جمع‌آوری ادمین.",
    ]),
    ("امنیت", [
        "ارتباط با HTTPS؛ دیتابیس گوشی با رمزنگاری SQLCipher و کلید Keystore (مرحلهٔ بعد).",
        "در سرور همهٔ جدول‌های تازه قفل‌اند؛ فقط جدول‌های مرجع خواندنی‌اند و هر کار از راه تابع‌هایی انجام می‌شود که صاحب درخواست را از توکن اپ پیدا می‌کنند.",
        "موبایل، کد ملی و شبا رمزشده ذخیره می‌شوند و هش فقط برای جست‌وجو و یکتایی است. از توکن ورود فقط هشش روی سرور است.",
        "جدول آنتن‌ها دیگر برای عموم خواندنی نیست؛ داده داخل خود اپ است.",
    ]),
    ("ورود و حساب", [
        "اولین نصب: حساب مهمان، وصل به شناسهٔ گوشی.",
        "شناسهٔ گوشی آخرین گوشی کاربر است و تکراری مجاز است (چند حساب روی یک گوشی).",
        "ورود روی گوشی تازه با کد پیامکی؛ گوشی قبلی در اولین اتصال فقط از همان حساب خارج می‌شود.",
        "اشتراک بدون احراز هم ممکن است (روی همان گوشی). سفرهای پیش از احراز بعداً امتیاز می‌گیرند، ولی تا احراز در رقابت واقعی و جایزه نیستند.",
        "خروج: اول صف ارسال فرستاده می‌شود، بعد دادهٔ آن کاربر از گوشی پاک می‌شود.",
    ]),
    ("دسترسی‌ها", [
        "<b>رایگان:</b> مسیریابی ساده، معرفی و داستان ایستگاه‌ها، دیدن فروشگاه‌ها، پروفایل، صندوق پیام، دیدن ماموریت‌ها، دیدن گفتگو و بازی، بازی دونفره، انتقادات، تنظیمات.",
        "<b>فقط اشتراک:</b> نقشهٔ زنده و تشخیص ایستگاه، ردیابی و آلارم، حرکت زندهٔ قطارها، آنالیز سفرهای من، آواتار ویژه، سفرهای منتخب.",
        "<b>فقط احراز هویت:</b> کیف پول و پرداخت (۱)، دعوت دوستان (۱)، امتیاز و رقابت و مدال‌ها (۱)، گزارش فروشگاه تازه (۱)، دست‌فروش (۲)، فروشگاه (۳).",
        "<b>اشتراک و احراز:</b> ارسال پیام، بازی و مسابقهٔ آنلاین، ماموریت‌های گفتگو و بازی.",
        "سطح‌های احراز: ۱ موبایل و کد ملی (شاهکار)، ۲ به‌علاوهٔ کارت ملی، ۳ به‌علاوهٔ جواز کسب. ادمین نسخهٔ جدا دارد.",
        "فعال بودن هر بخش، نیاز به اشتراک و سطح احراز فقط در جدول <code dir='ltr'>all_section_isactive_subscription_account</code> است. کپی آن در <code dir='ltr'>base_setting</code> نگه داشته نمی‌شود.",
    ]),
    ("کد معرف", [
        "هر دو طرف احراز هویت کرده باشند؛ کد مال خود کاربر نباشد؛ گوشی‌ها متفاوت باشند (وگرنه «باید گوشی‌ها متفاوت باشند»).",
        "هر کاربر یک بار و هر گوشی یک بار جایزه می‌گیرد؛ سقف تعداد دعوت ندارد.",
        "جایزه برای هر دو طرف: ۷ روز اشتراک و ۵۰۰ امتیاز.",
    ]),
    ("کیف پول", [
        "دفتر دوطرفه به ریال: هر عملیات دو ردیف با جمع صفر؛ کلید یکتای درخواست مانع کسر دوباره؛ اصلاح فقط با تراکنش برگشتی.",
        "انتقال بین کاربران (هر دو احرازشده) با نمایش نام گیرنده؛ فهرست مخاطبان؛ خرید از فروشنده بدون کارمزد.",
        "سقف روزانه: کاربر عادی برداشت ۱۰۰ هزار و انتقال یا خرید ۲۰ میلیون تومان؛ فروشنده برداشت نامحدود. همه از جدول سقف‌ها قابل تغییرند.",
        "خرید اشتراک از کیف پول ممکن است. شارژ کارت بلیت مترو و BRT یکی است. خرید شارژ و بستهٔ اینترنت حذف شد.",
        "پیامک، شاهکار، درگاه و تسویه تا وصل شدن سرویس‌دهنده «فعلاً در دسترس نیست» می‌گویند. انتشار بعد از گرفتن مجوزها.",
    ]),
    ("فروشگاه، گفتگو، امتیاز", [
        "هر کاربر چند فروشگاه (هر کدام با تأیید ادمین) و می‌تواند هم فروشگاه هم دست‌فروش باشد. نظر فقط بعد از خرید و یک بار.",
        "پیام حداکثر ۵۰ نویسه، هر ۱۰ ثانیه یکی، ۱۵ دقیقه نگهداری و بعد پاک شدن از دیتابیس، پنهان شدن با ۳ گزارش، فیلتر کلمات، نام کوتاه نمایشی.",
        "امتیاز: ایستگاه ۱۰، ایستگاه تازه ۳۰، سفر ۲۰، خط کامل ۳۰۰ و مدال؛ سقف روزانهٔ سفر ۱۵۰۰. امتیاز «ثبت داده» برای کاربر عادی حذف شد.",
        "سرور سفرهای ناممکن را رد می‌کند؛ آنتن‌های کاربر عادی فرستاده نمی‌شود؛ برندگان با بررسی ادمین؛ سفرهای خام ۲ سال.",
    ]),
    ("دیتابیس گوشی", [
        "<b>reference.db:</b> دادهٔ مرجع (داخل اپ، با بستهٔ سرور یک‌جا جایگزین می‌شود).",
        "<b>user.db:</b> سفرها، امتیاز موقت، مدال، ماموریت، سفر منتخب، پیام‌ها و اشتراک امضاشده.",
        "<b>outbox.db:</b> صف ارسال؛ هر ردیف فقط بعد از تأیید سرور پاک می‌شود.",
        "<b>survey.db:</b> فقط نسخهٔ ادمین.",
        "روی گوشی ذخیره نمی‌شود: کیف پول، تراکنش‌ها، مدارک، موبایل و کد ملی کامل، فروشگاه‌ها، گفتگو و رتبه‌بندی.",
    ]),
]


def tables() -> dict[str, list[str]]:
    sql = (HERE / "schema_v2.sql").read_text(encoding="utf-8")
    out = {}
    for m in re.finditer(r"create table if not exists public\.(\w+) \(", sql):
        depth, i = 1, m.end()
        while depth:
            depth += {"(": 1, ")": -1}.get(sql[i], 0)
            i += 1
        name, body = m.group(1), sql[m.end():i - 1]
        cols = []
        for part in re.split(r",\s*(?![^()]*\))", body):
            word = part.strip().split()[0] if part.strip() else ""
            if word and word not in ("primary", "unique", "check", "--") and re.fullmatch(r"[a-z_0-9]+", word):
                cols.append(word)
        out[name] = cols
    return out


def font(file: str) -> str:
    return base64.b64encode((FONTS / file).read_bytes()).decode()


def main() -> None:
    cols = tables()
    missing = [t for _, _, ts in GROUPS for t in ts if t not in cols]
    assert not missing, missing
    # Every table of the schema is on the page (a new one must be given its group).
    ungrouped = sorted(set(cols) - {t for _, _, ts in GROUPS for t in ts})
    assert not ungrouped, f"no group for: {ungrouped}"
    cards = []
    for title, kind, names in GROUPS:
        items = []
        for t in names:
            rows = "".join(f"<tr><td dir='ltr'>{c}</td><td>{html.escape(COLUMNS.get(c, ''))}</td></tr>" for c in cols[t])
            items.append(f"<details><summary><b>{html.escape(TABLES[t])}</b> <code dir='ltr'>{t}</code></summary>"
                         f"<table><tr><th>ستون</th><th>معنی</th></tr>{rows}</table></details>")
        cards.append(f"<section><h3>{title} <span class='tag'>{kind}</span></h3>{''.join(items)}</section>")
    existing = "".join(f"<li><code dir='ltr'>{t}</code> {html.escape(d)}</li>" for t, d in EXISTING)
    rules = "".join(f"<section><h3>{h}</h3><ul>{''.join(f'<li>{x}</li>' for x in items)}</ul></section>" for h, items in RULES)
    total = len(set(t for _, _, ts in GROUPS for t in ts))
    page = f"""<!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>طرح دیتابیس مترومکس</title>
<style>
@font-face{{font-family:V;src:url(data:font/ttf;base64,{font('vazirmatn_regular.ttf')}) format('truetype');font-weight:400}}
@font-face{{font-family:V;src:url(data:font/ttf;base64,{font('vazirmatn_bold.ttf')}) format('truetype');font-weight:700}}
:root{{--bg:#f6f6f2;--card:#fff;--ink:#1d1d1f;--muted:#666;--line:#e3e3dc;--accent:#f5b800;--tag:#fff4cc}}
@media (prefers-color-scheme:dark){{:root{{--bg:#121214;--card:#1c1c20;--ink:#ececec;--muted:#a3a3a3;--line:#2e2e34;--tag:#3a3115}}}}
*{{box-sizing:border-box}}body{{margin:0;background:var(--bg);color:var(--ink);font:15px/1.9 V,Tahoma,sans-serif}}
main{{max-width:980px;margin:auto;padding:24px 16px}}h1{{margin:0 0 4px}}h2{{border-right:5px solid var(--accent);padding-right:10px;margin-top:36px}}
section{{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:14px 18px;margin:12px 0}}
h3{{margin:4px 0 8px}}.tag{{font-size:12px;background:var(--tag);border-radius:8px;padding:2px 8px;font-weight:400}}
details{{border-top:1px solid var(--line);padding:6px 0}}summary{{cursor:pointer}}code{{color:var(--muted);font-size:13px}}
table{{border-collapse:collapse;width:100%;margin:8px 0}}td,th{{border-bottom:1px solid var(--line);padding:4px 8px;text-align:right}}
th{{color:var(--muted);font-weight:400}}td[dir=ltr]{{font-family:Consolas,monospace;font-size:13px;text-align:left;width:40%}}
p.note{{color:var(--muted)}}
</style></head><body><main>
<h1>طرح دیتابیس آنلاین و گوشی مترومکس</h1>
<p class="note">نسخهٔ ۲ (آذر ۱۴۰۵). همان چیزی است که روی Supabase ساخته شده: {total} جدول تازه، و جدول‌های قبلی مترو با همان نام ماندند.</p>
<h2>قاعده‌ها</h2>{rules}
<h2>جدول‌های تازه</h2><p class="note">روی نام هر جدول بزنید تا ستون‌هایش باز شود.</p>{''.join(cards)}
<h2>جدول‌های قبلی که ماندند</h2><section><ul>{existing}</ul></section>
</main></body></html>"""
    OUT.write_text(page, encoding="utf-8")
    print(OUT, f"{len(page) // 1024} KB, {total} tables")


if __name__ == "__main__":
    main()
