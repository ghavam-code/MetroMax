"""The online database (Supabase) layout: every table of data/metro_master.db under a readable English name, every
column with a readable name, each with a Persian description (shown in the Supabase dashboard as the comment).

Types: "ms" = epoch milliseconds in SQLite, stored as timestamptz online; "bool" = 0/1 in SQLite.
public = everyone (the app's publishable key) may read it; the others only the owner (database password / service key).
"""

# (old table, new table, Persian description, public read, primary key (new names), columns)
# column: (old name, new name, type, Persian description)
TABLES = [
    ("line", "metro_lines", "خطوط مترو و بی‌آرتی", True, ["line_id"], [
        ("id", "line_id", "text", "شناسه خط، مثل tehran-1"),
        ("ref", "line_number", "text", "شماره خط که به مسافر نشان داده می‌شود"),
        ("network", "network", "text", "شبکه: مترو تهران، کرج، بی‌آرتی"),
        ("name_fa", "name_persian", "text", "نام فارسی"),
        ("name_en", "name_english", "text", "نام انگلیسی"),
        ("color", "color_hex", "text", "رنگ خط ‎#RRGGBB"),
        ("active", "is_active", "bool", "خط فعال است"),
    ]),
    ("station", "stations", "ایستگاه‌ها", True, ["station_id"], [
        ("id", "station_id", "integer", "شناسه ثابت ایستگاه"),
        ("name_fa", "name_persian", "text", "نام فارسی"),
        ("name_en", "name_english", "text", "نام انگلیسی"),
        ("lat", "latitude", "double precision", "عرض جغرافیایی"),
        ("lon", "longitude", "double precision", "طول جغرافیایی"),
        ("osm_ids", "openstreetmap_ids", "text", "شناسه‌های OpenStreetMap (با ; جدا)"),
        ("underground", "is_underground", "bool", "زیرزمینی است (خالی = نامعلوم)"),
        ("map_x", "map_x", "double precision", "مختصات افقی روی نقشه شماتیک"),
        ("map_y", "map_y", "double precision", "مختصات عمودی روی نقشه شماتیک"),
        ("surface", "is_ground_level", "bool", "ایستگاه روی زمین است"),
        ("active", "is_active", "bool", "ایستگاه فعال است"),
    ]),
    ("route", "line_directions", "هر جهت حرکت یک خط (رفت یا برگشت)", True, ["direction_id"], [
        ("id", "direction_id", "text", "شناسه جهت"),
        ("line_id", "line_id", "text", "خط"),
        ("osm_id", "openstreetmap_id", "bigint", "شناسه در OpenStreetMap"),
        ("name_fa", "name_persian", "text", "نام فارسی (از ... به ...)"),
        ("name_en", "name_english", "text", "نام انگلیسی"),
    ]),
    ("route_stop", "direction_stops", "ایستگاه‌های هر جهت به ترتیب", True, ["direction_id", "stop_order"], [
        ("route_id", "direction_id", "text", "جهت"),
        ("seq", "stop_order", "integer", "ترتیب ایستگاه در این جهت"),
        ("station_id", "station_id", "integer", "ایستگاه"),
        ("service", "trains_stop_here", "bool", "قطار اینجا توقف می‌کند"),
        ("surface", "platform_is_ground_level", "bool", "سکوی این خط روی زمین است"),
    ]),
    ("geo_track", "track_points", "نقاط مسیر واقعی ریل بین دو ایستگاه", True, ["line_id", "from_station_id", "to_station_id", "point_order"], [
        ("line_id", "line_id", "text", "خط"),
        ("station_a", "from_station_id", "integer", "ایستگاه مبدأ این تکه"),
        ("station_b", "to_station_id", "integer", "ایستگاه مقصد این تکه"),
        ("seq", "point_order", "integer", "ترتیب نقطه"),
        ("lat", "latitude", "double precision", "عرض جغرافیایی"),
        ("lon", "longitude", "double precision", "طول جغرافیایی"),
    ]),
    ("track_bend", "map_track_bends", "خم‌های خط روی نقشه شماتیک", True, ["line_id", "from_station_id", "to_station_id", "point_order"], [
        ("line_id", "line_id", "text", "خط"),
        ("station_a", "from_station_id", "integer", "ایستگاه مبدأ"),
        ("station_b", "to_station_id", "integer", "ایستگاه مقصد"),
        ("seq", "point_order", "integer", "ترتیب"),
        ("x", "map_x", "double precision", "مختصات افقی"),
        ("y", "map_y", "double precision", "مختصات عمودی"),
    ]),
    ("line_time", "line_timings", "زمان‌بندی کلی هر خط (فاصله قطارها، اولین و آخرین)", True, ["line_id"], [
        ("line_id", "line_id", "text", "خط"),
        ("hop_s", "seconds_between_stations", "integer", "ثانیه از یک ایستگاه تا بعدی (با توقف)"),
        ("headway_day_s", "daytime_headway_seconds", "integer", "فاصله دو قطار در روز (ثانیه)"),
        ("headway_night_s", "night_headway_seconds", "integer", "فاصله دو قطار در شب (ثانیه)"),
        ("first_s", "first_departure_second_of_day", "integer", "اولین حرکت، ثانیه پس از نیمه‌شب"),
        ("last_s", "last_departure_second_of_day", "integer", "آخرین حرکت، ثانیه پس از نیمه‌شب"),
    ]),
    ("tt_pattern", "timetable_patterns", "الگوهای جدول زمانی رسمی (هر جهت و نوع روز)", True, ["pattern_id"], [
        ("id", "pattern_id", "integer", "شناسه الگو"),
        ("route_id", "direction_id", "text", "جهت"),
        ("day_type", "day_type", "text", "نوع روز: weekday, thursday, friday, any"),
        ("express", "is_express", "integer", "۱: قطار سریع‌السیر (EXP) که فقط در بعضی ایستگاه‌ها می‌ایستد"),
        ("source", "source", "text", "منبع"),
        ("sheet", "source_sheet", "text", "برگه منبع"),
    ]),
    ("tt_pattern_stop", "timetable_pattern_stops", "زمان رسیدن به هر ایستگاه در یک الگو", True, ["pattern_id", "stop_order"], [
        ("pattern_id", "pattern_id", "integer", "الگو"),
        ("seq", "stop_order", "integer", "ترتیب"),
        ("station_id", "station_id", "integer", "ایستگاه"),
        ("offset_s", "seconds_after_first_station", "integer", "ثانیه پس از حرکت از ایستگاه اول"),
    ]),
    ("tt_trip", "timetable_trips", "حرکت‌های قطار در هر الگو", True, ["pattern_id", "trip_number"], [
        ("pattern_id", "pattern_id", "integer", "الگو"),
        ("trip_no", "trip_number", "integer", "شماره حرکت"),
        ("start_s", "departure_second_of_day", "integer", "زمان حرکت از ایستگاه اول، ثانیه پس از نیمه‌شب"),
    ]),
    ("cell_station", "signal_station_map", "نگاشت دکل‌های موبایل (سرویس‌دهنده) به ایستگاه", True, None, [
        ("mcc", "country_code", "text", "کد کشور (MCC)"),
        ("mnc", "operator_code", "text", "کد اپراتور (MNC)"),
        ("rat", "radio_type", "text", "نوع شبکه: LTE, NR, WCDMA, GSM"),
        ("cid", "cell_id", "bigint", "شناسه سلول"),
        ("station_id", "station_id", "integer", "ایستگاه"),
        ("status", "status", "text", "وضعیت: candidate, verified, conflict, rejected"),
        ("weight", "weight", "double precision", "وزن شواهد"),
        ("share", "share_of_cell", "double precision", "سهم این ایستگاه از کل وزن این سلول"),
        ("samples", "sample_count", "integer", "تعداد نمونه"),
        ("devices", "device_count", "integer", "تعداد گوشی‌هایی که دیده‌اند"),
        ("days", "day_count", "integer", "تعداد روزهایی که دیده شده"),
        ("rsrp_avg", "average_signal_dbm", "double precision", "میانگین قدرت سیگنال (dBm)"),
        ("area_code", "area_code", "integer", "کد ناحیه (TAC/LAC)"),
        ("pci", "physical_cell_id", "integer", "شناسه فیزیکی سلول (PCI)"),
        ("arfcn", "frequency_channel", "integer", "کانال فرکانس (ARFCN)"),
        ("updated_at", "updated_at", "ms", "آخرین به‌روزرسانی"),
        ("line_id", "line_id", "text", "خط (اگر فقط روی یک خط دیده شده)"),
        ("route_id", "direction_id", "text", "جهت (اگر فقط روی یک جهت دیده شده)"),
    ]),
    ("neighbor_station", "neighbour_signal_station_map", "نگاشت سلول‌های همسایه (کانال + PCI) به ایستگاه", True, None, [
        ("mcc", "country_code", "text", "کد کشور"),
        ("mnc", "operator_code", "text", "کد اپراتور"),
        ("rat", "radio_type", "text", "نوع شبکه"),
        ("arfcn", "frequency_channel", "integer", "کانال فرکانس"),
        ("pci", "physical_cell_id", "integer", "شناسه فیزیکی سلول"),
        ("station_id", "station_id", "integer", "ایستگاه"),
        ("status", "status", "text", "وضعیت"),
        ("weight", "weight", "double precision", "وزن شواهد"),
        ("share", "share_of_cell", "double precision", "سهم این ایستگاه"),
        ("samples", "sample_count", "integer", "تعداد نمونه"),
        ("devices", "device_count", "integer", "تعداد گوشی"),
        ("days", "day_count", "integer", "تعداد روز"),
        ("rsrp_avg", "average_signal_dbm", "double precision", "میانگین قدرت سیگنال"),
        ("updated_at", "updated_at", "ms", "آخرین به‌روزرسانی"),
    ]),
    ("device", "recording_phones", "گوشی‌هایی که داده ثبت کرده‌اند", False, ["phone_id"], [
        ("hash", "phone_id", "text", "شناسه تصادفی نصب برنامه"),
        ("role", "role", "text", "نقش: user, trusted, admin, blocked"),
        ("trust", "trust_score", "double precision", "اعتماد ۰ تا ۱"),
        ("model", "phone_model", "text", "مدل گوشی"),
        ("first_seen", "first_seen_at", "ms", "اولین بار"),
        ("last_seen", "last_seen_at", "ms", "آخرین بار"),
        ("agreed", "agreed_count", "integer", "دفعات هم‌نظری با دیگران"),
        ("disagreed", "disagreed_count", "integer", "دفعات اختلاف با دیگران"),
    ]),
    ("import_batch", "imported_files", "فایل‌های خروجی گوشی که وارد شده‌اند", False, ["file_id"], [
        ("id", "file_id", "integer", "شناسه"),
        ("file_name", "file_name", "text", "نام فایل"),
        ("sha256", "file_sha256", "text", "اثر انگشت فایل (هیچ فایلی دوبار وارد نمی‌شود)"),
        ("imported_at", "imported_at", "ms", "زمان ورود"),
        ("device_hash", "phone_id", "text", "گوشی"),
        ("app_version", "app_version", "text", "نسخه برنامه"),
        ("format", "file_format", "text", "قالب فایل"),
    ]),
    ("session", "recording_sessions", "هر بار ثبت (سفر یا نقشه‌برداری)", False, ["session_id"], [
        ("id", "session_id", "text", "شناسه"),
        ("device_hash", "phone_id", "text", "گوشی"),
        ("batch_id", "file_id", "integer", "فایلی که از آن آمده"),
        ("mode", "mode", "text", "نوع: survey (نقشه‌برداری) یا trip (سفر)"),
        ("started_at", "started_at", "ms", "شروع"),
        ("ended_at", "ended_at", "ms", "پایان"),
    ]),
    ("scan", "scans", "هر اسکن ۳ ثانیه‌ای", False, ["scan_id"], [
        ("id", "scan_id", "bigint", "شناسه"),
        ("session_id", "session_id", "text", "جلسه ثبت"),
        ("t", "scanned_at", "ms", "زمان"),
        ("motion", "motion", "text", "حرکت: STILL, MOVING, UNKNOWN"),
        ("pressure", "air_pressure_hpa", "double precision", "فشار هوا"),
        ("motion_level", "motion_level", "double precision", "شدت حرکت"),
        ("est_station_id", "estimated_station_id", "integer", "ایستگاهی که برنامه حدس زد"),
        ("est_p", "estimated_probability", "double precision", "احتمال آن حدس"),
        ("est_line_id", "estimated_line_id", "text", "خط حدس‌زده"),
        ("gps_lat", "gps_latitude", "double precision", "عرض GPS"),
        ("gps_lon", "gps_longitude", "double precision", "طول GPS"),
        ("gps_acc", "gps_accuracy_m", "double precision", "دقت GPS (متر)"),
        ("gps_speed", "gps_speed_mps", "double precision", "سرعت GPS (متر بر ثانیه)"),
        ("gps_age_ms", "gps_age_ms", "bigint", "عمر موقعیت GPS (میلی‌ثانیه)"),
    ]),
    ("scan_cell", "scan_signals", "سلول‌هایی که در هر اسکن دیده شد", False, None, [
        ("scan_id", "scan_id", "bigint", "اسکن"),
        ("slot", "sim_slot", "integer", "شماره سیم‌کارت"),
        ("mcc", "country_code", "text", "کد کشور"),
        ("mnc", "operator_code", "text", "کد اپراتور"),
        ("rat", "radio_type", "text", "نوع شبکه"),
        ("registered", "is_serving", "bool", "سلول سرویس‌دهنده (نه همسایه)"),
        ("area_code", "area_code", "integer", "کد ناحیه"),
        ("cid", "cell_id", "bigint", "شناسه سلول"),
        ("pci", "physical_cell_id", "integer", "شناسه فیزیکی"),
        ("arfcn", "frequency_channel", "integer", "کانال فرکانس"),
        ("rsrp", "signal_rsrp_dbm", "integer", "قدرت سیگنال RSRP"),
        ("rsrq", "signal_rsrq_db", "integer", "کیفیت سیگنال RSRQ"),
    ]),
    ("label", "scan_station_labels", "ایستگاه واقعی هر اسکن (برچسب)", False, ["scan_id"], [
        ("scan_id", "scan_id", "bigint", "اسکن"),
        ("station_id", "station_id", "integer", "ایستگاه واقعی"),
        ("method", "labelled_by", "text", "روش برچسب: survey, confirm, sandwich"),
        ("confidence", "confidence", "double precision", "اطمینان"),
        ("line_id", "line_id", "text", "خط"),
        ("route_id", "direction_id", "text", "جهت"),
    ]),
    ("mark", "station_marks", "علامت‌هایی که کاربر زد (رسیدم، بله، نه)", False, ["mark_id"], [
        ("id", "mark_id", "bigint", "شناسه"),
        ("session_id", "session_id", "text", "جلسه"),
        ("t", "marked_at", "ms", "زمان"),
        ("station_id", "station_id", "integer", "ایستگاه"),
        ("kind", "kind", "text", "نوع: arrived, confirm_yes, confirm_no"),
        ("line_id", "line_id", "text", "خط"),
    ]),
    ("session_event", "session_events", "رویدادهای هر جلسه (رسیدن، هشدار، ...)", False, ["event_id"], [
        ("id", "event_id", "bigint", "شناسه"),
        ("session_id", "session_id", "text", "جلسه"),
        ("t", "happened_at", "ms", "زمان"),
        ("type", "event_type", "text", "نوع رویداد"),
        ("station_id", "station_id", "integer", "ایستگاه"),
        ("line_id", "line_id", "text", "خط"),
        ("value", "value", "double precision", "مقدار"),
        ("detail", "detail", "text", "جزئیات"),
    ]),
]

# Tables the app writes to (not in the master DB).
APP_TABLES_SQL = """
create table if not exists public.phone_uploads (
    upload_id bigint generated always as identity primary key,
    uploaded_at timestamptz not null default now(),
    phone_id text not null,
    app_version text,
    file_name text not null,
    contents jsonb not null
);
comment on table public.phone_uploads is 'داده‌هایی که نسخهٔ مدیریت «مترومکس مدیریت» در گوشی جمع کرده و فرستاده (بعد در گوشی پاک می‌شود)؛ ابزار PC آن را وارد جدول‌های بالا می‌کند';
comment on column public.phone_uploads.upload_id is 'شناسه';
comment on column public.phone_uploads.uploaded_at is 'زمان رسیدن';
comment on column public.phone_uploads.phone_id is 'گوشی فرستنده';
comment on column public.phone_uploads.app_version is 'نسخه برنامه';
comment on column public.phone_uploads.file_name is 'نام فایل در گوشی';
comment on column public.phone_uploads.contents is 'محتوای فایل (JSON)';
alter table public.phone_uploads enable row level security;
drop policy if exists "the app may only add" on public.phone_uploads;
create policy "the app may only add" on public.phone_uploads for insert to anon, authenticated with check (pg_column_size(contents) < 5000000 and length(phone_id) between 8 and 80);
grant usage on schema public to anon, authenticated;
grant insert on public.phone_uploads to anon, authenticated;
"""
