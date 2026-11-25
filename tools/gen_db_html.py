# -*- coding: utf-8 -*-
"""Draws the database structure (now, and the proposed SQL Server one) as one offline HTML page.

python tools/gen_db_html.py  ->  docs/proposals/database-structure.html
Words live in tools/db_doc_data.py; row counts are read from data/metro_master.db.
"""
import base64
import sqlite3
import sys
from html import escape
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from db_doc_data import CUR, FUT  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs/proposals/database-structure.html"
FONT_DIR = ROOT / "android/app/src/main/res/font"

GROUPS_CUR = [
    ("ref", "۱) مرجع: خط‌ها، ایستگاه‌ها، مسیرها", "دانسته‌های ثابت دربارهٔ شبکه. از OpenStreetMap و فایل‌های رسمی می‌آید و به برنامه می‌رسد."),
    ("tt", "۲) جدول زمانی رسمی", "ساعت حرکت قطارها؛ برای «قطار بعدی» و نمایش قطارهای زنده."),
    ("raw", "۳) دادهٔ خام گوشی‌ها", "آنچه گوشی‌ها فرستاده‌اند. هیچ‌کدام تفسیر نشده است."),
    ("derived", "۴) دادهٔ مشتق (دانش)", "از دادهٔ خام ساخته می‌شود و هر وقت لازم باشد دوباره ساخته می‌شود. cell_station همان ایده است."),
]
GROUPS_FUT = [
    ("ref", "schema: ref — مرجع", "همان مرجع امروز، مرتب‌تر. فقط‌خواندنی برای API و نسخه‌دار."),
    ("obs", "schema: obs — مشاهدات", "دادهٔ خام ورودی؛ بزرگ‌ترین جدول‌ها، با پارتیشن و columnstore."),
    ("kn", "schema: kn — دانش", "نتیجهٔ تحلیل؛ فقط روی سرور می‌ماند و به گوشی‌ها نمی‌رسد."),
    ("app", "schema: app — کاربران و بخش‌های اجتماعی", "وقتی سرور شد: حساب، فروشگاه، گفتگو، بازخورد."),
]

JOURNEY = [
    ("۱", "کاربر «شروع جستجو» را می‌زند", "گوشی یک جلسه می‌سازد.", "session"),
    ("۲", "هر ۳ ثانیه یک اسکن", "گوشی آنتن‌های دو سیم‌کارت را می‌خواند: یک ردیف scan و چند ردیف scan_cell.", "scan، scan_cell"),
    ("۳", "برنامه ایستگاه را حدس می‌زند", "با جدول «آنتن ← ایستگاه» که داخل برنامه است. حدس در همان اسکن (est_station_id) ثبت می‌شود.", "cell_station (نسخهٔ تأییدشده)"),
    ("۴", "کاربر در «ثبت داده» می‌گوید کجاست", "علامتی با ایستگاه و خط ذخیره می‌شود.", "mark"),
    ("۵", "فایل JSON به کامپیوتر می‌رسد", "دستور import همه را وارد پایگاه اصلی می‌کند؛ فایل تکراری با هش رد می‌شود.", "import_batch، device، session، scan، scan_cell، mark، session_event"),
    ("۶", "برچسب‌زنی", "دستور label برای هر اسکن حدس می‌زند در کدام ایستگاه بوده (از علامت‌ها و ترتیب سفر).", "label"),
    ("۷", "ارتقا", "دستور promote برای هر آنتن وزن شواهد را جمع می‌کند و وضعیت می‌دهد: نامزد، تأییدشده، ناسازگار یا ردشده.", "cell_station، neighbor_station"),
    ("۸", "بستهٔ جدید برای برنامه", "دستور export-app فقط ردیف‌های تأییدشده را در metro.db می‌گذارد؛ در APK قرار می‌گیرد و برنامه را باهوش‌تر می‌کند.", "metro.db"),
]

GLOSSARY = [
    ("آنتن (سلول)", "برج مخابراتی که گوشی به آن وصل است یا آن را می‌شنود. هر آنتن یک «هویت» دارد (اپراتور، نوع، شماره)."),
    ("اسکن", "یک بار خواندن آنتن‌های اطراف، هر چند ثانیه یک بار."),
    ("جلسه", "از «شروع» تا «توقف»؛ همهٔ اسکن‌های یک سفر یا یک ثبت داده."),
    ("علامت", "چیزی که کاربر صریحاً می‌گوید، مثلاً «الان در ایستگاه تجریش هستم»."),
    ("برچسب", "حدس ما دربارهٔ اینکه یک اسکن در کدام ایستگاه گرفته شده."),
    ("تأییدشده (verified)", "آنتنی که شواهد کافی و سازگار از چند گوشی و چند روز دارد؛ فقط همین‌ها به برنامه می‌روند."),
    ("پارتیشن", "شکستن یک جدول بزرگ به قطعه‌های ماهانه تا پاک کردن و جست‌وجو سریع بماند."),
    ("columnstore", "نوع ذخیره‌سازی ستونی در SQL Server که جدول‌های میلیونی را چند برابر فشرده و تحلیل را سریع می‌کند."),
]

FONT_CSS = ""
for weight, name in ((400, "vazirmatn_regular"), (700, "vazirmatn_bold")):
    f = FONT_DIR / f"{name}.ttf"
    if f.exists():
        FONT_CSS += (f"@font-face{{font-family:'Vazir';font-weight:{weight};src:url(data:font/ttf;base64,"
                     f"{base64.b64encode(f.read_bytes()).decode()}) format('truetype')}}")


def counts() -> dict:
    out = {}
    try:
        db = sqlite3.connect(ROOT / "data/metro_master.db")
        for (t,) in db.execute("select name from sqlite_master where type='table'"):
            out[t] = db.execute(f'select count(*) from "{t}"').fetchone()[0]
    except Exception:
        pass
    return out


def fa(n) -> str:
    return str(n).translate(str.maketrans("0123456789", "۰۱۲۳۴۵۶۷۸۹"))


def table_card(name, t, count=None):
    rows = "".join(
        f"<tr><td class='n'>{escape(c)}</td><td class='ty'>{escape(ty)}</td><td class='k'>{escape(k)}</td><td>{escape(m)}</td><td class='ex'>{escape(e)}</td></tr>"
        for c, ty, k, m, e in t["cols"]
    )
    cnt = f"<span class='cnt'>{fa(count)} ردیف الان</span>" if count is not None else ""
    rep = f"<div class='rep'>جایگزین: <b>{escape(t['replaces'])}</b></div>" if t.get("replaces") else ""
    who = f"<div class='who'>{escape(t['who'])}</div>" if t.get("who") else ""
    return (f"<div class='card'><div class='ch'><span class='tn'>{escape(name)}</span><span class='tt'>{escape(t['title'])}</span>{cnt}</div>"
            f"<p><b>چه چیزی ذخیره می‌کند:</b> {escape(t['what'])}</p><p><b>چرا لازم است:</b> {escape(t['why'])}</p>{rep}{who}"
            f"<table><tr><th>ستون</th><th>نوع</th><th>کلید</th><th>معنی</th><th>مثال</th></tr>{rows}</table></div>")


def er(nodes, edges, w, h):
    s = [f"<svg viewBox='0 0 {w} {h}' class='er'><defs><marker id='ar' markerWidth='9' markerHeight='9' refX='8' refY='4.5' orient='auto'><path d='M0,0 L9,4.5 L0,9 z' fill='#8a6a00'/></marker></defs>"]
    for a, b, label in edges:
        ax, ay, aw, ah = nodes[a][:4]
        bx, by, bw, bh = nodes[b][:4]
        x1, y1 = ax + aw / 2, ay + ah / 2
        x2, y2 = bx + bw / 2, by + bh / 2
        # leave from the box edge facing the other box
        if abs(x2 - x1) > abs(y2 - y1):
            x1 = ax + (aw if x2 > x1 else 0)
            x2 = bx + (0 if x2 > x1 else bw)
            y1, y2 = ay + ah / 2, by + bh / 2
        else:
            y1 = ay + (ah if y2 > y1 else 0)
            y2 = by + (0 if y2 > y1 else bh)
            x1, x2 = ax + aw / 2, bx + bw / 2
        s.append(f"<line x1='{x1}' y1='{y1}' x2='{x2}' y2='{y2}' stroke='#8a6a00' stroke-width='1.6' marker-end='url(#ar)'/>")
        if label:
            s.append(f"<text x='{(x1 + x2) / 2}' y='{(y1 + y2) / 2 - 4}' font-size='10' fill='#666' text-anchor='middle'>{escape(label)}</text>")
    for name, (x, y, bw, bh, color, sub) in nodes.items():
        s.append(f"<rect x='{x}' y='{y}' width='{bw}' height='{bh}' rx='8' fill='{color}' stroke='#8a6a00'/>")
        s.append(f"<text x='{x + bw / 2}' y='{y + 18}' font-size='12.5' font-weight='bold' text-anchor='middle' direction='ltr'>{escape(name)}</text>")
        s.append(f"<text x='{x + bw / 2}' y='{y + 34}' font-size='10.5' fill='#555' text-anchor='middle'>{escape(sub)}</text>")
    s.append("</svg>")
    return "".join(s)


C_REF, C_RAW, C_DER, C_NEW = "#fff4cc", "#e9f1ff", "#e6f6e6", "#fde8ef"
ER_REF = er(
    {"line": (20, 20, 130, 44, C_REF, "خط"), "route": (200, 20, 130, 44, C_REF, "مسیر"), "route_stop": (380, 20, 150, 44, C_REF, "ایستگاه‌های مسیر"),
     "station": (580, 20, 130, 44, C_REF, "ایستگاه"), "line_time": (20, 100, 130, 44, C_REF, "زمان BRT"),
     "tt_pattern": (200, 100, 130, 44, C_REF, "الگوی حرکت"), "tt_pattern_stop": (380, 100, 150, 44, C_REF, "زمان ایستگاه‌ها"), "tt_trip": (200, 170, 130, 44, C_REF, "حرکت‌ها")},
    [("route", "line", "line_id"), ("route_stop", "route", "route_id"), ("route_stop", "station", "station_id"), ("line_time", "line", "line_id"),
     ("tt_pattern", "route", "route_id"), ("tt_pattern_stop", "tt_pattern", "pattern_id"), ("tt_pattern_stop", "station", "station_id"), ("tt_trip", "tt_pattern", "pattern_id")],
    740, 230)
ER_RAW = er(
    {"device": (20, 20, 120, 44, C_RAW, "گوشی"), "import_batch": (180, 20, 130, 44, C_RAW, "فایل واردشده"), "session": (350, 20, 120, 44, C_RAW, "جلسه"),
     "scan": (350, 110, 120, 44, C_RAW, "اسکن"), "scan_cell": (350, 200, 120, 44, C_RAW, "آنتن‌های اسکن"),
     "mark": (520, 20, 120, 44, C_RAW, "علامت کاربر"), "session_event": (520, 110, 130, 44, C_RAW, "رویداد"),
     "label": (180, 110, 130, 44, C_DER, "برچسب اسکن"), "cell_station": (180, 200, 130, 44, C_DER, "آنتن ← ایستگاه"), "station": (20, 200, 120, 44, C_REF, "ایستگاه")},
    [("import_batch", "device", "device_hash"), ("session", "import_batch", "batch_id"), ("session", "device", "device_hash"), ("scan", "session", "session_id"),
     ("scan_cell", "scan", "scan_id"), ("mark", "session", "session_id"), ("session_event", "session", "session_id"), ("label", "scan", "scan_id"),
     ("cell_station", "station", "station_id"), ("label", "station", "station_id")],
    700, 270)
ER_FUT = er(
    {"ref.Network": (20, 20, 120, 44, C_REF, "شبکه"), "ref.Line": (190, 20, 120, 44, C_REF, "خط (+شاخه)"), "ref.Station": (360, 20, 120, 44, C_REF, "ایستگاه"),
     "ref.Hop": (190, 100, 120, 44, C_REF, "پرش + ریل واقعی"), "ref.StationAlias": (360, 100, 130, 44, C_REF, "نام و تلفظ"),
     "obs.Cell": (20, 190, 120, 44, C_NEW, "هویت آنتن"), "obs.ScanCell": (190, 190, 120, 44, C_RAW, "آنتن‌های اسکن"), "obs.Scan": (360, 190, 120, 44, C_RAW, "اسکن"),
     "obs.Session": (530, 190, 120, 44, C_RAW, "جلسه"), "kn.CellStation": (20, 270, 130, 44, C_DER, "آنتن ← ایستگاه")},
    [("ref.Line", "ref.Network", ""), ("ref.Hop", "ref.Line", ""), ("ref.StationAlias", "ref.Station", ""), ("obs.ScanCell", "obs.Cell", "CellId"), ("obs.ScanCell", "obs.Scan", "ScanId"),
     ("obs.Scan", "obs.Session", "SessionId"), ("kn.CellStation", "obs.Cell", "CellId"), ("kn.CellStation", "ref.Station", "StationId")],
    700, 340)


def flow(boxes, w, h=110):
    s = [f"<svg viewBox='0 0 {w} {h}' class='er'><defs><marker id='fa' markerWidth='9' markerHeight='9' refX='8' refY='4.5' orient='auto'><path d='M0,0 L9,4.5 L0,9 z' fill='#8a6a00'/></marker></defs>"]
    x = w - 10
    prev = None
    for text, bw, color in boxes:
        x -= bw
        s.append(f"<rect x='{x}' y='25' width='{bw}' height='60' rx='10' fill='{color}' stroke='#8a6a00'/>")
        for i, line in enumerate(text.split("|")):
            s.append(f"<text x='{x + bw / 2}' y='{50 + i * 16}' font-size='12.5' text-anchor='middle'>{escape(line)}</text>")
        if prev is not None:
            s.append(f"<line x1='{prev}' y1='55' x2='{x + bw + 2}' y2='55' stroke='#8a6a00' stroke-width='2' marker-end='url(#fa)'/>")
        prev = x - 2
        x -= 32
    s.append("</svg>")
    return "".join(s)


FLOW_NOW = flow([("گوشی|(اسکن + علامت)", 130, C_RAW), ("فایل JSON|(دستی)", 120, C_RAW), ("کامپیوتر|پایگاه SQLite", 140, C_REF), ("label + promote|(برچسب و ارتقا)", 150, C_DER), ("metro.db|داخل APK", 120, C_REF)], 860)
FLOW_FUT = flow([("برنامه|(اسکن)", 110, C_RAW), ("API|(HTTPS + توکن)", 130, C_NEW), ("SQL Server|obs ← kn ← ref", 160, C_NEW), ("کار شبانه|(label/promote)", 140, C_DER), ("بستهٔ نسخه‌دار|فقط مرجع", 140, C_REF)], 860)

STORES = [
    ("گوشی — journal (Room)", "ثبت جلسه‌ها تا خروجی؛ یادگیری روی گوشی؛ فروشگاه‌ها؛ بازخورد", "session, scan, scan_cell, mark, event, learned_cell, learned_station, shop, product, review, vendor, feedback"),
    ("گوشی — مرجع (Room، فقط‌خواندنی)", "کپی تأییدشدهٔ دانش + مرجع از assets/database/metro.db", "line, station, route, route_stop, line_time, geo_track, tt_*, cell_station, neighbor_station"),
    ("گوشی — DataStore", "تنظیمات، پروفایل، کیف پول، اتاق گفتگو، پیشنهاد دسترسی‌ها", "کلید-مقدار؛ device_id هر نصب در settings"),
    ("گوشی — assets", "نقشهٔ خیابان‌ها، مرزها، صدای ایستگاه‌ها، معرفی ایستگاه‌ها", "tehran.bin، boundaries.bin، voice/*.mp3، guide.json"),
    ("کامپیوتر — پایگاه اصلی SQLite", "همه‌چیز: مرجع + دادهٔ خام همهٔ گوشی‌ها + دانش مشتق", "data/metro_master.db"),
]

CSS = FONT_CSS + """
:root{--g:#f5b800;--d:#6b5200;--bg:#f6f5f1}
*{box-sizing:border-box}
body{font-family:'Vazir',Tahoma,sans-serif;background:var(--bg);color:#1a1a1a;margin:0;padding:18px;max-width:1180px;margin-inline:auto;line-height:1.9;font-size:15px}
h1{font-size:28px;margin:6px 0}h2{font-size:23px;border-bottom:4px solid var(--g);padding-bottom:4px;margin-top:46px}h3{font-size:18px;color:var(--d);margin:28px 0 4px}
.lead{background:#fff;border-radius:14px;padding:14px 18px;box-shadow:0 1px 5px #0002}
.steps{display:grid;grid-template-columns:repeat(auto-fill,minmax(260px,1fr));gap:10px;counter-reset:s}
.step{background:#fff;border-radius:12px;padding:10px 12px;box-shadow:0 1px 4px #0002;border-top:4px solid var(--g)}
.step .no{display:inline-block;background:var(--g);border-radius:50%;width:26px;height:26px;text-align:center;font-weight:bold;margin-left:6px}
.step small{display:block;color:#8a6a00}
.gl{display:grid;grid-template-columns:repeat(auto-fill,minmax(300px,1fr));gap:8px}.gl div{background:#fff;border-radius:10px;padding:8px 12px;box-shadow:0 1px 3px #0002}
.stores{display:grid;grid-template-columns:repeat(auto-fill,minmax(330px,1fr));gap:10px}.store{background:#fff;border-radius:12px;padding:10px 14px;box-shadow:0 1px 4px #0002}.store b{color:var(--d)}.store code{font-size:12px;color:#555}
.card{background:#fff;border-radius:14px;padding:12px 14px;margin:12px 0;box-shadow:0 1px 5px #0002;overflow-x:auto}
.ch{display:flex;gap:10px;align-items:baseline;flex-wrap:wrap}.tn{font-family:Consolas,monospace;direction:ltr;background:#fff3c4;border-radius:6px;padding:0 8px;font-weight:bold}.tt{font-size:17px;font-weight:bold}
.cnt{margin-inline-start:auto;background:#eee;border-radius:12px;padding:0 10px;font-size:12px}
.card p{margin:4px 0}.rep,.who{font-size:13px;color:#555}
table{width:100%;border-collapse:collapse;font-size:13px;margin-top:6px}th{background:#faf2cf;text-align:right;padding:3px 6px}td{border-top:1px solid #eee;padding:3px 6px;vertical-align:top}
.n{font-family:Consolas,monospace;direction:ltr;text-align:left;color:#7a5c00;white-space:nowrap}.ty{direction:ltr;color:#666;white-space:nowrap}.k{color:#b8860b;font-weight:bold;direction:ltr;white-space:nowrap}.ex{direction:ltr;text-align:left;color:#444;font-family:Consolas,monospace;font-size:12px}
.er{width:100%;background:#fff;border-radius:12px;box-shadow:0 1px 4px #0002;margin:8px 0}.er text{font-family:'Vazir',Tahoma,sans-serif}
pre{direction:ltr;text-align:left;background:#1e1e1e;color:#e8e8e8;padding:14px;border-radius:12px;overflow:auto;font-size:12.5px;line-height:1.6}
.legend span{display:inline-block;border:1px solid #8a6a00;border-radius:6px;padding:0 10px;margin:2px;font-size:13px}
.map{width:100%;border-collapse:collapse;background:#fff;border-radius:12px;overflow:hidden}.map td,.map th{padding:6px 10px;border:1px solid #eee}
.warn{background:#fff0d6;border-right:5px solid #e08a00;padding:10px 14px;border-radius:10px}
li{margin:5px 0}
"""

SQL = """-- نمونهٔ ساخت (فشرده). همه‌چیز UTC؛ شناسه‌ها عددی؛ نوع‌ها عدد و جدول ثابت.
CREATE SCHEMA ref; CREATE SCHEMA obs; CREATE SCHEMA kn; CREATE SCHEMA app;

CREATE TABLE obs.Cell (
  CellId bigint IDENTITY PRIMARY KEY,
  Mcc smallint NOT NULL, Mnc smallint NOT NULL, Rat tinyint NOT NULL,
  Cid bigint NULL, AreaCode int NULL, Pci int NULL, Arfcn int NULL
);
CREATE UNIQUE INDEX UQ_Cell ON obs.Cell (Mcc, Mnc, Rat, Cid, Pci, Arfcn);

CREATE TABLE obs.ScanCell (
  ScanId bigint NOT NULL, CellId bigint NOT NULL, Slot tinyint NOT NULL,
  IsServing bit NOT NULL, Rsrp smallint NULL, Rsrq smallint NULL
);
CREATE CLUSTERED COLUMNSTORE INDEX CCI_ScanCell ON obs.ScanCell;

CREATE TABLE kn.CellStation (
  CellId bigint NOT NULL REFERENCES obs.Cell, StationId int NOT NULL REFERENCES ref.Station,
  LineId smallint NULL, Status tinyint NOT NULL, Weight float, Share float,
  Samples int, Devices int, Days int, UpdatedAt datetime2(0) NOT NULL,
  CONSTRAINT PK_CellStation PRIMARY KEY (CellId, StationId)
);
-- برنامه هرگز به SQL Server وصل نمی‌شود؛ فقط API، با یک کاربر کم‌دسترسی که فقط رویه‌های ذخیره‌شده را اجرا می‌کند.
"""

MAPPING = [
    ("line، station، route، route_stop", "ref.Line، ref.Station، ref.Route، ref.RouteStop", "همان مدل؛ شناسهٔ عددی و شاخه‌ها با ParentLineId"),
    ("track_bend + geo_track (هزار ردیف نقطه)", "ref.Hop (یک ردیف با خط واقعی)", "ساده‌تر و سریع‌تر؛ نقشهٔ ساده دیگر لازم نیست"),
    ("tt_pattern، tt_pattern_stop، tt_trip", "ref.Timetable*", "همان مفهوم"),
    ("device، import_batch، session", "obs.Device، obs.Upload، obs.Session", "هش‌ها باینری؛ زمان UTC"),
    ("scan + scan_cell (شش‌دهها هزار ردیف با هویت تکراری)", "obs.Scan + obs.ScanCell + obs.Cell", "هویت آنتن یک‌بار؛ حجم و سرعت بهتر"),
    ("session_event، mark", "obs.Event، obs.Mark", "نوع‌ها عدد"),
    ("label", "kn.Label", "قابل بازسازی"),
    ("cell_station + neighbor_station", "kn.CellStation", "یکی؛ فقط روی سرور"),
    ("shop، product، review، vendor، feedback (روی گوشی)", "app.* (روی سرور)", "ماندگار و قابل همگام‌سازی"),
    ("metro.db داخل APK", "ref.DatasetVersion + بستهٔ دانلودی بدون دانش آنتن", "دانش آنتن‌ها از گوشی خارج می‌شود"),
]

API = [
    ("POST /scan", "برنامه اسکن (چند آنتن) می‌فرستد و ایستگاه و احتمال را می‌گیرد؛ در پشت‌صحنه ذخیره هم می‌شود."),
    ("POST /upload", "ارسال بستهٔ ثبت داده؛ تکراری با هش بی‌اثر است."),
    ("GET /dataset/latest", "فهرست نسخهٔ جدید مرجع (خط‌ها، ایستگاه‌ها، جدول زمانی) با هش."),
    ("GET /dataset/{version}", "دانلود بستهٔ مرجع. دانش آنتن‌ها در آن نیست."),
    ("POST /feedback، /shops، /chat", "بخش‌های اجتماعی، با توکن حساب."),
]


def main() -> None:
    c = counts()
    cur_html = ""
    for key, title, sub in GROUPS_CUR:
        cur_html += f"<h3>{escape(title)}</h3><p>{escape(sub)}</p>" + "".join(table_card(n, t, c.get(n)) for n, t in CUR.items() if t["group"] == key)
    fut_html = ""
    for key, title, sub in GROUPS_FUT:
        fut_html += f"<h3>{escape(title)}</h3><p>{escape(sub)}</p>" + "".join(table_card(n, t) for n, t in FUT.items() if t["group"] == key)
    steps = "".join(f"<div class='step'><span class='no'>{n}</span><b>{escape(t)}</b><br>{escape(d)}<small>جدول‌ها: {escape(tb)}</small></div>" for n, t, d, tb in JOURNEY)
    glossary = "".join(f"<div><b>{escape(a)}:</b> {escape(b)}</div>" for a, b in GLOSSARY)
    stores = "".join(f"<div class='store'><b>{escape(a)}</b><br>{escape(b)}<br><code>{escape(cc)}</code></div>" for a, b, cc in STORES)
    mapping = "<table class='map'><tr><th>امروز</th><th>پیشنهادی</th><th>چرا</th></tr>" + "".join(f"<tr><td>{escape(a)}</td><td>{escape(b)}</td><td>{escape(cc)}</td></tr>" for a, b, cc in MAPPING) + "</table>"
    api = "<ul>" + "".join(f"<li><code>{escape(a)}</code> — {escape(b)}</li>" for a, b in API) + "</ul>"
    html = f"""<!doctype html><html lang="fa" dir="rtl"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>ساختار پایگاه داده مترومکس</title><style>{CSS}</style>
<h1>ساختار پایگاه داده مترومکس، از صفر تا صد</h1>
<div class="lead">این صفحه آفلاین است و فونت داخل خودش است. اول داستان یک سفر را می‌خوانید تا بفهمید داده از کجا می‌آید و به کجا می‌رود، بعد وضع فعلی جدول‌به‌جدول، بعد طرح پیشنهادی SQL Server.
هنوز چیزی در پروژه تغییر نکرده است. <div class="legend"><span>PK کلید اصلی</span><span>FK→x اتصال به جدول x</span><span>UQ یکتا</span><span>نوع* می‌تواند خالی باشد</span></div></div>

<h2>۰) داستان یک سفر</h2>
<div class="steps">{steps}</div>
<h3>واژه‌نامه</h3><div class="gl">{glossary}</div>

<h2>۱) وضع فعلی</h2>
<h3>داده در کجاها نگه داشته می‌شود</h3><div class="stores">{stores}</div>
<h3>جریان داده</h3>{FLOW_NOW}
<h3>نقشهٔ ارتباط جدول‌ها</h3>
<p>مرجع و جدول زمانی (زرد):</p>{ER_REF}
<p>دادهٔ خام (آبی) و دانش (سبز):</p>{ER_RAW}
{cur_html}
<div class="warn"><b>یک نکتهٔ مهم:</b> فایل <code>metro.db</code> با آنتن‌های تأییدشده بدون رمز داخل APK است و با باز کردن APK قابل استخراج است. طرح بعدی دقیقاً برای رفع همین است.</div>

<h2>۲) طرح پیشنهادی روی SQL Server</h2>
<p>چهار فکر اصلی: (۱) هویت آنتن فقط یک‌بار ذخیره شود؛ (۲) خام، دانش و مرجع در سه schema جدا باشند؛ (۳) شناسه‌ها عدد باشند و زمان‌ها UTC؛ (۴) برنامه هرگز مستقیم به پایگاه وصل نشود و دانش آنتن‌ها به گوشی‌ها نرسد.</p>
<h3>جریان داده در طرح جدید</h3>{FLOW_FUT}
<h3>نقشهٔ ارتباط</h3>{ER_FUT}
<h3>هر جدول امروز به چه جدولی تبدیل می‌شود</h3>{mapping}
{fut_html}
<h3>لایهٔ API (تنها در ارتباط با برنامه)</h3>{api}
<h3>نمونهٔ ساخت</h3><pre>{escape(SQL)}</pre>
<h3>مراحل مهاجرت</h3><ol>
<li>طرح را روی SQL Server بسازید و با یک اسکریپت Python محتوای SQLite فعلی را وارد کنید (آنتن‌ها اول به obs.Cell می‌روند).</li>
<li>API را با یک کاربر فقط‌دسترسی به رویه‌ها راه بیندازید؛ برنامه هیچ رشتهٔ اتصال ندارد.</li>
<li>برنامه به‌جای فایل خروجی، بسته را به API می‌فرستد.</li>
<li>تشخیص ایستگاه از گوشی به سرور منتقل می‌شود و فایل metro.db از APK حذف می‌شود.</li>
<li>کارهای label و promote به‌صورت شبانه روی سرور اجرا می‌شوند.</li>
</ol>
</html>"""
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(html, encoding="utf-8")
    print(OUT, len(html) // 1024, "KB")


main()
