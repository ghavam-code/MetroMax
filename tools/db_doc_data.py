# -*- coding: utf-8 -*-
"""The words of the database document: what every table keeps, column by column.

(column, type, key, meaning, example)   key: PK primary key, FK->table link, UQ unique, "" none; "*" after type = may be empty.
"""

CUR = {}   # current master database (SQLite on the PC)
CUR["line"] = dict(
    group="ref", title="خط", what="هر خط مترو یا BRT یک ردیف. «خط ۱ فرعی پرند» و «خط ۴ فرعی فرودگاه مهرآباد» هم هر کدام یک خط جدا هستند.",
    why="رنگ و نام خط از اینجا می‌آید و مسیرها به آن وصل می‌شوند.", who="نوشتن: fetch-osm / load-seed. خواندن: برنامه و همهٔ ابزارها.",
    cols=[("id", "TEXT", "PK", "کد یکتای خط", "tehran-1"), ("ref", "TEXT", "", "شمارهٔ خط که به مسافر نشان داده می‌شود", "1"),
          ("network", "TEXT", "", "شبکه", "متروی تهران"), ("name_fa / name_en", "TEXT", "", "نام فارسی و انگلیسی", "خط ۱ / Line 1"), ("color", "TEXT", "", "رنگ خط", "#FF0F04")])
CUR["station"] = dict(
    group="ref", title="ایستگاه", what="هر ایستگاه فیزیکی یک ردیف. ایستگاهی که چند خط دارد (تقاطع) فقط یک ردیف دارد و از چند مسیر به آن اشاره می‌شود.",
    why="پایهٔ همه‌چیز: مسیرها، آنتن‌ها، علامت‌های کاربر و جدول زمانی همه به شناسهٔ ایستگاه وصل می‌شوند.", who="نوشتن: fetch-osm / load-seed. خواندن: همه.",
    cols=[("id", "INTEGER", "PK", "شناسهٔ ثابت؛ هرگز دوباره استفاده نمی‌شود", "52"), ("name_fa / name_en", "TEXT", "", "نام ایستگاه", "تجریش / Tajrish"),
          ("lat, lon", "REAL*", "", "مختصات روی نقشه (ایستگاه‌های ساخته‌نشده خالی است)", "35.8043, 51.4332"), ("osm_ids", "TEXT", "", "شناسهٔ نقاط OSM که در این ایستگاه ادغام شده‌اند", "123;456"),
          ("underground", "INTEGER*", "", "زیرزمینی است؟", "1"), ("map_x, map_y", "REAL*", "", "جای ایستگاه در نقشهٔ ساده (دیگر استفاده نمی‌شود)", "12.5, 7.0")])
CUR["route"] = dict(
    group="ref", title="مسیر", what="یک جهت از یک خط (مثلاً «خط ۱ به سمت تجریش»). هر خط معمولاً دو مسیر دارد.",
    why="ترتیب ایستگاه‌ها و جهت حرکت از اینجا می‌آید.", who="نوشتن: fetch-osm. خواندن: برنامه.",
    cols=[("id", "TEXT", "PK", "کد مسیر", "tehran-1:7735255"), ("line_id", "TEXT", "FK→line", "این مسیر مال کدام خط است", "tehran-1"),
          ("osm_id", "INTEGER*", "", "شناسهٔ OSM", "7735255"), ("name_fa / name_en", "TEXT", "", "نام جهت", "به سمت تجریش")])
CUR["route_stop"] = dict(
    group="ref", title="ایستگاه‌های مسیر", what="فهرست ایستگاه‌های هر مسیر به ترتیب.", why="می‌گوید ایستگاه بعدی کدام است و کدام ایستگاه‌ها «از آن عبور می‌کنند و نمی‌ایستند».",
    who="نوشتن: load-seed. خواندن: برنامه (موتور ردیابی، مسیریابی).",
    cols=[("route_id", "TEXT", "PK FK→route", "کدام مسیر", "tehran-1:7735255"), ("seq", "INTEGER", "PK", "شمارهٔ ترتیب (۰، ۱، ۲ …)", "0"),
          ("station_id", "INTEGER", "FK→station", "کدام ایستگاه", "78"), ("service", "INTEGER", "", "۱ = قطار می‌ایستد؛ ۰ = عبور بدون توقف", "1")])
CUR["track_bend"] = dict(
    group="ref", title="پیچ مسیر (نقشهٔ ساده)", what="نقطه‌های خمیدگی خط بین دو ایستگاه در نقشهٔ ساده.", why="فقط برای کشیدن نقشهٔ ساده بود که حالا حذف شده؛ می‌توان پاک کرد.",
    who="نوشتن: diagram.py. خواندن: برنامه (قدیمی).",
    cols=[("line_id, station_a, station_b, seq", "", "PK", "کدام پرش و کدام نقطه", "tehran-1, 52, 53, 0"), ("x, y", "REAL", "", "مختصات روی نقشهٔ ساده", "3.2, 1.1")])
CUR["geo_track"] = dict(
    group="ref", title="مسیر واقعی ریل", what="نقطه‌های واقعی ریل بین دو ایستگاه مجاور، از OSM.", why="نقشهٔ واقعی مترو با پیچ‌وخم‌های واقعی از اینجا کشیده می‌شود.",
    who="نوشتن: fetch-tracks. خواندن: برنامه.",
    cols=[("line_id, station_a, station_b, seq", "", "PK", "کدام پرش و کدام نقطه (از a به b)", "tehran-1, 52, 53, 17"), ("lat, lon", "REAL", "", "نقطهٔ ریل", "35.80, 51.43")])
CUR["line_time"] = dict(
    group="ref", title="زمان BRT", what="برای هر خط BRT: زمان تقریبی بین دو ایستگاه و فاصلهٔ اتوبوس‌ها.", why="BRT جدول زمانی ندارد؛ تخمین زمان رسیدن از اینجاست.",
    who="نوشتن: fetch-brt. خواندن: برنامه (مسیریابی).",
    cols=[("line_id", "TEXT", "PK FK→line", "خط BRT", "brt-1"), ("hop_s", "INTEGER", "", "ثانیه از یک ایستگاه تا بعدی", "144"),
          ("headway_day_s / headway_night_s", "INTEGER", "", "فاصلهٔ اتوبوس‌ها روز و شب (ثانیه)", "120 / 1800"), ("first_s, last_s", "INTEGER*", "", "اولین و آخرین اتوبوس؛ خالی = همهٔ روز", "21600")])
CUR["tt_pattern"] = dict(
    group="tt", title="الگوی حرکت قطار", what="یک الگوی ثابت: «در روز کاری، مسیر X با این فاصله‌های زمانی بین ایستگاه‌ها حرکت می‌کند».", why="پایهٔ نمایش قطارهای زنده و «قطار بعدی تا چند دقیقه».",
    who="نوشتن: timetable.py از فایل رسمی. خواندن: برنامه.",
    cols=[("id", "INTEGER", "PK", "شناسه", "5"), ("route_id", "TEXT", "FK→route", "مسیر", "tehran-1:7735255"), ("day_type", "TEXT", "", "نوع روز", "weekday / thursday / friday"), ("source, sheet", "TEXT*", "", "از کدام فایل رسمی", "line1")])
CUR["tt_pattern_stop"] = dict(
    group="tt", title="زمان ایستگاه‌ها در الگو", what="هر ایستگاه چند ثانیه بعد از شروع حرکت قطار می‌رسد.", why="با جمع کردن با ساعت شروع، ساعت رسیدن به هر ایستگاه به‌دست می‌آید.",
    who="نوشتن: timetable.py. خواندن: برنامه.",
    cols=[("pattern_id", "INTEGER", "PK FK→tt_pattern", "کدام الگو", "5"), ("seq", "INTEGER", "PK", "ترتیب", "3"), ("station_id", "INTEGER", "FK→station", "ایستگاه", "54"), ("offset_s", "INTEGER", "", "ثانیه پس از شروع", "420")])
CUR["tt_trip"] = dict(
    group="tt", title="حرکت‌ها", what="هر ردیف یک قطار در روز: چه ساعتی از ایستگاه اول حرکت می‌کند.", why="با الگو ترکیب می‌شود تا برنامهٔ کامل روز مشخص شود.",
    who="نوشتن: timetable.py. خواندن: برنامه.",
    cols=[("pattern_id", "INTEGER", "PK FK→tt_pattern", "کدام الگو", "5"), ("trip_no", "INTEGER", "PK", "شمارهٔ قطار", "12"), ("start_s", "INTEGER", "", "ثانیه پس از نیمه‌شب", "21900")])
CUR["device"] = dict(
    group="raw", title="گوشی", what="هر نصب برنامه یک ردیف، فقط با یک هش تصادفی (بدون نام و شماره).", why="می‌فهمیم هر داده از کدام گوشی آمده و چقدر به آن اعتماد کنیم.",
    who="نوشتن: import. خواندن: promote (محاسبهٔ اعتماد).",
    cols=[("hash", "TEXT", "PK", "شناسهٔ تصادفی نصب", "c36805bd…"), ("role", "TEXT", "", "نقش: user / trusted / admin / blocked", "admin"), ("trust", "REAL", "", "اعتماد ۰ تا ۱", "0.5"),
          ("model", "TEXT*", "", "مدل گوشی", "HONOR X7c"), ("first_seen / last_seen", "INTEGER", "", "اولین و آخرین بار دیده‌شدن", ""), ("agreed / disagreed", "INTEGER", "", "چند بار با نتیجهٔ نهایی هم‌نظر یا مخالف بود", "40 / 2")])
CUR["import_batch"] = dict(
    group="raw", title="فایل واردشده", what="هر فایل JSON که از گوشی آمده یک ردیف.", why="جلوی وارد شدن دوبارهٔ همان فایل را می‌گیرد (با هش فایل).",
    who="نوشتن/خواندن: import.",
    cols=[("id", "INTEGER", "PK", "شماره", "3"), ("file_name", "TEXT", "", "نام فایل", "metromax-c36805bd-20261106.json"), ("sha256", "TEXT", "UQ", "هش محتوای فایل", ""),
          ("imported_at", "INTEGER", "", "زمان وارد شدن", ""), ("device_hash", "TEXT", "FK→device", "از کدام گوشی", ""), ("app_version, format", "TEXT", "", "نسخهٔ برنامه و قالب فایل", "1.1.5 / metromax.export.v1")])
CUR["session"] = dict(
    group="raw", title="جلسه", what="از زدن «شروع» تا «توقف»؛ یا یک جلسهٔ جستجو (trip) یا ثبت داده (survey).", why="همهٔ اسکن‌ها و علامت‌ها به یک جلسه وصل‌اند تا بدانیم کدام در یک سفر بودند.",
    who="نوشتن: import. خواندن: label، review.",
    cols=[("id", "TEXT(uuid)", "PK", "شناسهٔ ساخته‌شده روی گوشی", "a1b2…"), ("device_hash", "TEXT", "FK→device", "گوشی", ""), ("batch_id", "INTEGER", "FK→import_batch", "کدام فایل", "3"),
          ("mode", "TEXT", "", "survey یا trip", "survey"), ("started_at / ended_at", "INTEGER", "", "زمان شروع و پایان (میلی‌ثانیه)", "")])
CUR["scan"] = dict(
    group="raw", title="اسکن", what="هر چند ثانیه یک بار گوشی آنتن‌های اطراف را می‌خواند و یک ردیف اینجا می‌نشیند.", why="مواد خام تشخیص ایستگاه. بزرگ‌ترین جدول ماست.",
    who="نوشتن: import. خواندن: label.",
    cols=[("id", "INTEGER", "PK", "شناسه", "9101"), ("session_id", "TEXT", "FK→session", "جلسه", ""), ("t", "INTEGER", "", "زمان (میلی‌ثانیه)", ""),
          ("motion / motion_level", "TEXT / REAL*", "", "ایستاده یا در حرکت (از روی آنتن‌ها) و شدت", "STILL"), ("pressure", "REAL*", "", "فشار هوا اگر گوشی فشارسنج داشته باشد", "1012.3"),
          ("est_station_id, est_p, est_line_id", "", "", "برداشت خود برنامه در همان لحظه و احتمال آن", "52, 0.93"), ("gps_lat/lon/acc/speed/age_ms", "REAL*", "", "نقطهٔ GPS همان لحظه (فقط BRT)", "")])
CUR["scan_cell"] = dict(
    group="raw", title="آنتن‌های هر اسکن", what="هر اسکن چند آنتن دارد (از هر دو سیم‌کارت)؛ هر آنتن یک ردیف.", why="این جدول است که بعداً با برچسب ایستگاه، «آنتن ← ایستگاه» را می‌سازد.",
    who="نوشتن: import. خواندن: label، promote.",
    cols=[("scan_id", "INTEGER", "FK→scan", "اسکن", ""), ("slot", "INTEGER", "", "سیم‌کارت ۱ یا ۲", "0"), ("mcc, mnc, rat", "TEXT", "", "اپراتور و نسل (LTE/NR/…)", "432, 11, LTE"),
          ("registered", "INTEGER", "", "۱ = آنتن اصلی که به آن وصل است", "1"), ("area_code, cid, pci, arfcn", "INTEGER*", "", "هویت و فرکانس آنتن", ""), ("rsrp, rsrq", "INTEGER*", "", "شدت و کیفیت سیگنال", "-85")])
CUR["session_event"] = dict(
    group="raw", title="رویداد", what="هر اتفاق مهم در جلسه: شروع، توقف، رسیدن به ایستگاه، قطع شدن موقعیت، هشدار …", why="برای فهمیدن اینکه برنامه در یک سفر چه کرد و کجا مشکل داشت.",
    who="نوشتن: import. خواندن: review.",
    cols=[("id", "INTEGER", "PK", "شناسه", ""), ("session_id", "TEXT", "FK→session", "جلسه", ""), ("t", "INTEGER", "", "زمان", ""), ("type", "TEXT", "", "نوع رویداد", "ARRIVED"),
          ("station_id, line_id", "", "", "اگر مربوط به ایستگاه یا خط باشد", "52"), ("value, detail", "REAL*/TEXT*", "", "عدد و توضیح", "")])
CUR["mark"] = dict(
    group="raw", title="علامت کاربر", what="چیزی که کاربر صریحاً گفته: «الان در ایستگاه X هستم» (ثبت داده) یا «بله/خیر» به پرسش.", why="مهم‌ترین حقیقت زمینه‌ای؛ برچسب‌زنی بیشتر بر پایهٔ این علامت‌هاست.",
    who="نوشتن: import. خواندن: label.",
    cols=[("id", "INTEGER", "PK", "شناسه", ""), ("session_id", "TEXT", "FK→session", "جلسه", ""), ("t", "INTEGER", "", "زمان", ""), ("station_id", "INTEGER", "FK→station", "ایستگاهی که کاربر گفت", "52"),
          ("kind", "TEXT", "", "arrived / confirm_yes / confirm_no", "arrived"), ("line_id", "TEXT*", "", "خط سکو، اگر مشخص باشد", "tehran-1")])
CUR["label"] = dict(
    group="derived", title="برچسب اسکن", what="هر اسکن چقدر مطمئن به یک ایستگاه برچسب خورده و با چه روشی.", why="این جدول از اسکن‌ها و علامت‌ها ساخته می‌شود و جلوتر به cell_station تبدیل می‌شود. هر وقت لازم شد دوباره ساخته می‌شود.",
    who="نوشتن: label. خواندن: promote.",
    cols=[("scan_id", "INTEGER", "PK FK→scan", "اسکن", ""), ("station_id", "INTEGER", "FK→station", "ایستگاه برچسب‌خورده", "52"), ("method", "TEXT", "", "survey / confirm / sandwich / gps", "survey"),
          ("confidence", "REAL", "", "اطمینان ۰ تا ۱", "0.9"), ("line_id, route_id", "TEXT*", "", "سکو و جهت، اگر معلوم شود", "")])
CUR["cell_station"] = dict(
    group="derived", title="آنتن ← ایستگاه (ایدهٔ اصلی)", what="برای هر آنتن، در کدام ایستگاه دیده می‌شود و با چه اطمینانی. فقط ردیف‌های «تأییدشده» به برنامه می‌رسند.", why="این همان دانشی است که ایده را می‌سازد. برنامه با آن از روی آنتن‌ها می‌فهمد کجاست.",
    who="نوشتن: promote. خواندن: app_export (به برنامه می‌رود).",
    cols=[("mcc, mnc, rat, cid", "", "PK", "هویت کامل آنتن", ""), ("station_id", "INTEGER", "PK FK→station", "ایستگاه", "52"),
          ("status", "TEXT", "", "candidate (نامزد) / verified (تأییدشده) / conflict (ناسازگار) / rejected (ردشده)", "verified"),
          ("weight, share, samples, devices, days", "", "", "وزن شواهد، سهم، تعداد نمونه، تعداد گوشی، تعداد روز", ""), ("line_id, route_id", "TEXT*", "", "سکو و جهتی که این آنتن پوشش می‌دهد", ""), ("rsrp_avg, area_code, pci, arfcn", "", "", "مشخصات سیگنال", "")])
CUR["neighbor_station"] = dict(
    group="derived", title="همسایه ← ایستگاه", what="آنتن‌های همسایه هویت کامل ندارند (فقط فرکانس و PCI)؛ شواهد ضعیف‌تر با همان قواعد.", why="تشخیص را در جاهایی که آنتن اصلی ناشناس است کمک می‌کند.",
    who="نوشتن: promote. خواندن: app_export.",
    cols=[("mcc, mnc, rat, arfcn, pci", "", "PK", "هویت ناقص آنتن همسایه", ""), ("station_id", "INTEGER", "PK FK→station", "ایستگاه", ""), ("status, weight, share, samples, devices, days", "", "", "مثل cell_station", "")])

# ----------------------------------------------------------------------------- future
FUT = {}
FUT["ref.Network"] = dict(
    group="ref", title="شبکه", what="مترو یا BRT (و در آینده شاید اتوبوس‌رانی).", why="جایگزین ستون متنی network؛ تعیین حالت (مترو/BRT) بدون حدس از روی اسم.",
    replaces="line.network", cols=[("NetworkId", "tinyint", "PK", "شناسه", "1"), ("Code", "varchar(20)", "UQ", "کد", "TEHRAN_METRO"), ("Mode", "tinyint", "", "۱ مترو، ۲ BRT", "1")])
FUT["ref.Line"] = dict(
    group="ref", title="خط", what="همهٔ خط‌ها. شاخه‌ها (پرند، مهرآباد) با ParentLineId به خط اصلی وصل می‌شوند.", why="یک الگو برای همه؛ تعویض در ایستگاه مشترک و شاخه‌ها بدون استثنا در کد.",
    replaces="line", cols=[("LineId", "smallint", "PK", "شناسهٔ عددی", "1"), ("Code", "varchar(20)", "UQ", "کد خوانا", "tehran-1p"), ("NetworkId", "tinyint", "FK→Network", "شبکه", "1"),
                           ("ParentLineId", "smallint*", "FK→Line", "اگر شاخه است، خط اصلی", "1"), ("NameFa / NameEn", "nvarchar", "", "نام‌ها", "خط ۱ فرعی پرند"), ("Color", "char(7)", "", "رنگ", "#FF0F04"), ("Ref", "varchar(8)", "", "نمایش", "1P")])
FUT["ref.Station"] = dict(
    group="ref", title="ایستگاه", what="ایستگاه یکتا با نوع مکانی (geography) برای محاسبهٔ فاصله و نزدیک‌ترین ایستگاه با خود SQL Server.", why="فاصله و جست‌وجوی مکانی بدون کد اضافه.",
    replaces="station", cols=[("StationId", "int", "PK", "همان شناسهٔ فعلی (بدون تغییر)", "52"), ("NameFa / NameEn", "nvarchar", "", "نام", "تجریش"), ("Geo", "geography*", "", "نقطه", "POINT(51.43 35.80)"), ("IsUnderground", "bit*", "", "زیرزمینی", "1")])
FUT["ref.StationAlias"] = dict(
    group="ref", title="نام‌های دیگر و تلفظ", what="هر ایستگاه می‌تواند چند نام داشته باشد: املای دیگر، انگلیسی، تلفظ برای صدا.", why="تلفظ صدای ایستگاه‌ها الان در یک فایل CSV جدا است؛ اینجا کنار خود ایستگاه می‌نشیند.",
    replaces="tools/voice_pronunciations.csv + نام‌ها", cols=[("StationId", "int", "FK→Station", "ایستگاه", "60"), ("Kind", "tinyint", "", "۱ نام دیگر، ۲ انگلیسی، ۳ تلفظ", "3"), ("Text", "nvarchar", "", "متن", "مُصَلّایِ اِمامِ خُمِینی")])
FUT["ref.Route / RouteStop"] = dict(
    group="ref", title="مسیر و ایستگاه‌های مسیر", what="مثل امروز: ترتیب ایستگاه‌ها در یک جهت.", why="همان مدل، فقط با شناسهٔ عددی و بدون متن.",
    replaces="route, route_stop", cols=[("RouteId", "int", "PK", "مسیر", ""), ("LineId", "smallint", "FK→Line", "خط", ""), ("Direction", "tinyint", "", "جهت", ""), ("RouteStop(RouteId, Seq, StationId, InService)", "", "PK مرکب", "ایستگاه‌ها", "")])
FUT["ref.Hop"] = dict(
    group="ref", title="پرش بین دو ایستگاه مجاور", what="هر دو ایستگاه مجاور روی یک خط یک ردیف، با خط واقعی ریل به‌صورت یک مقدار geography.", why="جایگزین هر دو جدول track_bend و geo_track (هزار ردیف نقطه‌ای)؛ یک ردیف به‌جای ده‌ها.",
    replaces="track_bend, geo_track", cols=[("HopId", "int", "PK", "شناسه", ""), ("LineId", "smallint", "FK→Line", "خط", ""), ("FromStationId / ToStationId", "int", "UQ مرکب", "دو ایستگاه", "52 → 53"), ("Geo", "geography", "", "LINESTRING واقعی", "")])
FUT["ref.Timetable*"] = dict(
    group="ref", title="جدول زمانی", what="Pattern / PatternStop / Trip مثل امروز، با نام‌های یکدست.", why="تغییری در مفهوم نیست؛ فقط اندازه و نام‌ها مرتب می‌شود.",
    replaces="tt_pattern, tt_pattern_stop, tt_trip", cols=[("PatternId", "int", "PK", "", ""), ("RouteId", "int", "FK→Route", "", ""), ("DayType", "tinyint", "", "کاری/پنج‌شنبه/جمعه", "")])
FUT["ref.DatasetVersion"] = dict(
    group="ref", title="نسخهٔ دادهٔ منتشرشده", what="هر بار که بستهٔ جدیدی برای برنامه ساخته می‌شود یک ردیف.", why="برنامه می‌داند نسخهٔ کدام داده را دارد و فایل دانلودشده سالم است (هش).",
    replaces="data_version داخل metro.db", cols=[("Version", "int", "PK", "", "1794033814"), ("BuiltAt", "datetime2", "", "", ""), ("Sha256", "binary(32)", "", "هش بسته", ""), ("Notes", "nvarchar", "", "", "")])
FUT["obs.Cell"] = dict(
    group="obs", title="هویت آنتن (یک‌بار)", what="هر آنتن یکتا فقط یک بار ذخیره می‌شود و بقیهٔ جدول‌ها فقط شمارهٔ آن را نگه می‌دارند.", why="امروز هر ردیف scan_cell همهٔ فیلدهای هویت را تکرار می‌کند (۶۰هزار بار برای ۲۰۰ آنتن). با این جدول حجم و join چند برابر کوچک‌تر می‌شود.",
    replaces="ستون‌های هویت در scan_cell و cell_station", cols=[("CellId", "bigint", "PK", "شناسهٔ داخلی", "1001"), ("Mcc / Mnc", "smallint", "", "اپراتور", "432 / 11"), ("Rat", "tinyint", "", "نسل", "LTE"), ("Cid", "bigint*", "", "", ""), ("AreaCode / Pci / Arfcn", "int*", "", "", ""), ("UQ", "", "UQ", "(Mcc,Mnc,Rat,Cid,Pci,Arfcn)", "")])
FUT["obs.Device"] = dict(
    group="obs", title="گوشی", what="مثل امروز، با نقش و اعتماد.", why="Token هش‌شده است؛ مقدار اصلی هیچ‌جا ذخیره نمی‌شود.",
    replaces="device", cols=[("DeviceId", "bigint", "PK", "", ""), ("Token", "binary(32)", "UQ", "هش توکن", ""), ("Role", "tinyint", "", "", ""), ("Trust", "decimal(4,3)", "", "", ""), ("Model", "nvarchar*", "", "", "")])
FUT["obs.Upload / Session"] = dict(
    group="obs", title="بسته و جلسه", what="Upload هر بستهٔ ارسالی (با هش، دوبار ثبت نمی‌شود). Session جلسه، با زمان UTC.", why="ارسال تکراری بی‌خطر است؛ زمان‌ها همه UTC تا بعداً جابه‌جایی ساعت بهار/پاییز دردسر نسازد.",
    replaces="import_batch, session", cols=[("UploadId", "bigint", "PK", "", ""), ("Sha256", "binary(32)", "UQ", "", ""), ("SessionId", "uniqueidentifier", "PK", "", ""), ("StartedAt / EndedAt", "datetime2(3)", "", "UTC", "")])
FUT["obs.Scan"] = dict(
    group="obs", title="اسکن", what="مثل امروز، پارتیشن ماهانه.", why="پارتیشن‌بندی ماهانه نگه‌داری و پاک کردن دادهٔ قدیمی را آسان و سریع می‌کند.",
    replaces="scan", cols=[("ScanId", "bigint", "PK", "", ""), ("SessionId", "uniqueidentifier", "FK→Session", "", ""), ("T", "datetime2(3)", "", "UTC", ""), ("Motion", "tinyint", "", "", ""), ("Gps…", "", "", "نقطه، دقت، سرعت", ""), ("EstStationId / EstP / EstLineId", "", "", "", "")])
FUT["obs.ScanCell"] = dict(
    group="obs", title="آنتن‌های اسکن", what="فقط شمارهٔ اسکن، شمارهٔ آنتن و سیگنال.", why="با columnstore حدود ۱۰ برابر فشرده‌تر است و تحلیل‌ها سریع‌تر.",
    replaces="scan_cell", cols=[("ScanId", "bigint", "FK→Scan", "", ""), ("CellId", "bigint", "FK→Cell", "", ""), ("Slot", "tinyint", "", "", ""), ("IsServing", "bit", "", "", ""), ("Rsrp / Rsrq", "smallint*", "", "", "")])
FUT["obs.Event / Mark"] = dict(
    group="obs", title="رویداد و علامت", what="مثل امروز، ولی نوع‌ها عدد با یک جدول ثابت برای نام آن‌ها.", why="فضا و سرعت؛ ولی معنی‌ها در یک جدول ثابت خوانا می‌مانند.",
    replaces="session_event, mark", cols=[("SessionId", "uniqueidentifier", "FK", "", ""), ("T", "datetime2(3)", "", "", ""), ("Type / Kind", "tinyint", "", "", ""), ("StationId / LineId", "", "FK", "", "")])
FUT["kn.CellStation"] = dict(
    group="kn", title="آنتن ← ایستگاه (ایدهٔ اصلی، فقط روی سرور)", what="همان cell_station و neighbor_station، یکی شده؛ هر ردیف یک آنتن (CellId) و یک ایستگاه.", why="دانشی که ایده را می‌سازد. در طرح جدید هرگز به گوشی نمی‌رسد: برنامه اسکن می‌فرستد و فقط نتیجه را می‌گیرد.",
    replaces="cell_station + neighbor_station", cols=[("CellId", "bigint", "PK FK→Cell", "", ""), ("StationId", "int", "PK FK→Station", "", ""), ("LineId", "smallint*", "FK→Line", "", ""), ("Status", "tinyint", "", "نامزد/تأییدشده/ناسازگار/ردشده", ""), ("Weight, Share, Samples, Devices, Days", "", "", "", ""), ("UpdatedAt", "datetime2(0)", "", "", "")])
FUT["kn.Label"] = dict(
    group="kn", title="برچسب اسکن", what="مثل label؛ قابل بازسازی.", why="در صورت نیاز با رویه‌های ذخیره‌شده دوباره ساخته می‌شود.",
    replaces="label", cols=[("ScanId", "bigint", "PK", "", ""), ("StationId", "int", "FK→Station", "", ""), ("Method", "tinyint", "", "", ""), ("Confidence", "decimal(4,3)", "", "", "")])
FUT["app.*"] = dict(
    group="app", title="حساب، پروفایل، فروشگاه، گفتگو، بازخورد", what="وقتی سرور شد: Account (کاربر)، Profile/Points، Shop/Product/Review/Vendor (به‌جای owner_device، AccountId)، ChatRoom/ChatMessage، Feedback.", why="امروز این‌ها روی گوشی نگه داشته می‌شوند و با پاک شدن برنامه از بین می‌روند؛ با سرور ماندگار و قابل همگام‌سازی می‌شوند.",
    replaces="shop, product, review, vendor, feedback (گوشی) + DataStore پروفایل", cols=[("AccountId", "bigint", "PK", "", ""), ("MobileHash", "binary(32)", "", "", ""), ("ProUntil", "datetime2*", "", "", ""), ("ShopId / MessageId / FeedbackId", "bigint", "PK", "", ""), ("Text", "nvarchar(50 یا 800)", "", "طول مطابق قواعد برنامه", "")])
