# پایگاه داده آنلاین (Supabase): نام جدول‌ها و ستون‌ها

> **مرجع فنی تاریخی** · آخرین تغییر پیش از سامان‌دهی 2026-12-07 · [نمایهٔ مستندات](DOCUMENTATION_INDEX.md)
> فرهنگ نام جدول‌ها. مجوز و طرح واقعی باید با SQL همان نسخه تطبیق داده شود.

طرح ۲ (آذر ۱۴۰۵) جدول‌های کاربر، کیف پول، فروشگاه، گفتگو، سفر و تنظیمات را اضافه کرد: فهرست و قاعده‌هایش در `docs/database-design.html` و `docs/DATABASE_DESIGN.md` است. دسترسی هر بخش در `all_section_isactive_subscription_account` است، نه در `base_setting`. جدول‌های زیر همان‌اند که بودند.

نام قدیمی (فایل metro_master.db) ← نام جدید آنلاین. «همه می‌خوانند» یعنی برنامه با کلید عمومی فقط می‌تواند بخواند؛ بقیه فقط با رمز مدیر.

## `metro_lines` — خطوط مترو و بی‌آرتی
قبلاً `line` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `id` | `line_id` | شناسه خط، مثل tehran-1 |
| `ref` | `line_number` | شماره خط که به مسافر نشان داده می‌شود |
| `network` | `network` | شبکه: مترو تهران، کرج، بی‌آرتی |
| `name_fa` | `name_persian` | نام فارسی |
| `name_en` | `name_english` | نام انگلیسی |
| `color` | `color_hex` | رنگ خط ‎#RRGGBB |
| `active` | `is_active` | خط فعال است |

## `stations` — ایستگاه‌ها
قبلاً `station` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `id` | `station_id` | شناسه ثابت ایستگاه |
| `name_fa` | `name_persian` | نام فارسی |
| `name_en` | `name_english` | نام انگلیسی |
| `lat` | `latitude` | عرض جغرافیایی |
| `lon` | `longitude` | طول جغرافیایی |
| `osm_ids` | `openstreetmap_ids` | شناسه‌های OpenStreetMap (با ; جدا) |
| `underground` | `is_underground` | زیرزمینی است (خالی = نامعلوم) |
| `map_x` | `map_x` | مختصات افقی روی نقشه شماتیک |
| `map_y` | `map_y` | مختصات عمودی روی نقشه شماتیک |
| `surface` | `is_ground_level` | ایستگاه روی زمین است |
| `active` | `is_active` | ایستگاه فعال است |

## `line_directions` — هر جهت حرکت یک خط (رفت یا برگشت)
قبلاً `route` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `id` | `direction_id` | شناسه جهت |
| `line_id` | `line_id` | خط |
| `osm_id` | `openstreetmap_id` | شناسه در OpenStreetMap |
| `name_fa` | `name_persian` | نام فارسی (از ... به ...) |
| `name_en` | `name_english` | نام انگلیسی |

## `direction_stops` — ایستگاه‌های هر جهت به ترتیب
قبلاً `route_stop` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `route_id` | `direction_id` | جهت |
| `seq` | `stop_order` | ترتیب ایستگاه در این جهت |
| `station_id` | `station_id` | ایستگاه |
| `service` | `trains_stop_here` | قطار اینجا توقف می‌کند |
| `surface` | `platform_is_ground_level` | سکوی این خط روی زمین است |

## `track_points` — نقاط مسیر واقعی ریل بین دو ایستگاه
قبلاً `geo_track` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `line_id` | `line_id` | خط |
| `station_a` | `from_station_id` | ایستگاه مبدأ این تکه |
| `station_b` | `to_station_id` | ایستگاه مقصد این تکه |
| `seq` | `point_order` | ترتیب نقطه |
| `lat` | `latitude` | عرض جغرافیایی |
| `lon` | `longitude` | طول جغرافیایی |

## `map_track_bends` — خم‌های خط روی نقشه شماتیک
قبلاً `track_bend` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `line_id` | `line_id` | خط |
| `station_a` | `from_station_id` | ایستگاه مبدأ |
| `station_b` | `to_station_id` | ایستگاه مقصد |
| `seq` | `point_order` | ترتیب |
| `x` | `map_x` | مختصات افقی |
| `y` | `map_y` | مختصات عمودی |

## `line_timings` — زمان‌بندی کلی هر خط (فاصله قطارها، اولین و آخرین)
قبلاً `line_time` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `line_id` | `line_id` | خط |
| `hop_s` | `seconds_between_stations` | ثانیه از یک ایستگاه تا بعدی (با توقف) |
| `headway_day_s` | `daytime_headway_seconds` | فاصله دو قطار در روز (ثانیه) |
| `headway_night_s` | `night_headway_seconds` | فاصله دو قطار در شب (ثانیه) |
| `first_s` | `first_departure_second_of_day` | اولین حرکت، ثانیه پس از نیمه‌شب |
| `last_s` | `last_departure_second_of_day` | آخرین حرکت، ثانیه پس از نیمه‌شب |

## `timetable_patterns` — الگوهای جدول زمانی رسمی (هر جهت و نوع روز)
قبلاً `tt_pattern` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `id` | `pattern_id` | شناسه الگو |
| `route_id` | `direction_id` | جهت |
| `day_type` | `day_type` | نوع روز: weekday, thursday, friday, any |
| `source` | `source` | منبع |
| `sheet` | `source_sheet` | برگه منبع |

## `timetable_pattern_stops` — زمان رسیدن به هر ایستگاه در یک الگو
قبلاً `tt_pattern_stop` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `pattern_id` | `pattern_id` | الگو |
| `seq` | `stop_order` | ترتیب |
| `station_id` | `station_id` | ایستگاه |
| `offset_s` | `seconds_after_first_station` | ثانیه پس از حرکت از ایستگاه اول |

## `timetable_trips` — حرکت‌های قطار در هر الگو
قبلاً `tt_trip` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `pattern_id` | `pattern_id` | الگو |
| `trip_no` | `trip_number` | شماره حرکت |
| `start_s` | `departure_second_of_day` | زمان حرکت از ایستگاه اول، ثانیه پس از نیمه‌شب |

## `signal_station_map` — نگاشت دکل‌های موبایل (سرویس‌دهنده) به ایستگاه
قبلاً `cell_station` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `mcc` | `country_code` | کد کشور (MCC) |
| `mnc` | `operator_code` | کد اپراتور (MNC) |
| `rat` | `radio_type` | نوع شبکه: LTE, NR, WCDMA, GSM |
| `cid` | `cell_id` | شناسه سلول |
| `station_id` | `station_id` | ایستگاه |
| `status` | `status` | وضعیت: candidate, verified, conflict, rejected |
| `weight` | `weight` | وزن شواهد |
| `share` | `share_of_cell` | سهم این ایستگاه از کل وزن این سلول |
| `samples` | `sample_count` | تعداد نمونه |
| `devices` | `device_count` | تعداد گوشی‌هایی که دیده‌اند |
| `days` | `day_count` | تعداد روزهایی که دیده شده |
| `rsrp_avg` | `average_signal_dbm` | میانگین قدرت سیگنال (dBm) |
| `area_code` | `area_code` | کد ناحیه (TAC/LAC) |
| `pci` | `physical_cell_id` | شناسه فیزیکی سلول (PCI) |
| `arfcn` | `frequency_channel` | کانال فرکانس (ARFCN) |
| `updated_at` | `updated_at` | آخرین به‌روزرسانی |
| `line_id` | `line_id` | خط (اگر فقط روی یک خط دیده شده) |
| `route_id` | `direction_id` | جهت (اگر فقط روی یک جهت دیده شده) |

## `neighbour_signal_station_map` — نگاشت سلول‌های همسایه (کانال + PCI) به ایستگاه
قبلاً `neighbor_station` · همه می‌خوانند

| قدیم | جدید | معنی |
|---|---|---|
| `mcc` | `country_code` | کد کشور |
| `mnc` | `operator_code` | کد اپراتور |
| `rat` | `radio_type` | نوع شبکه |
| `arfcn` | `frequency_channel` | کانال فرکانس |
| `pci` | `physical_cell_id` | شناسه فیزیکی سلول |
| `station_id` | `station_id` | ایستگاه |
| `status` | `status` | وضعیت |
| `weight` | `weight` | وزن شواهد |
| `share` | `share_of_cell` | سهم این ایستگاه |
| `samples` | `sample_count` | تعداد نمونه |
| `devices` | `device_count` | تعداد گوشی |
| `days` | `day_count` | تعداد روز |
| `rsrp_avg` | `average_signal_dbm` | میانگین قدرت سیگنال |
| `updated_at` | `updated_at` | آخرین به‌روزرسانی |

## `recording_phones` — گوشی‌هایی که داده ثبت کرده‌اند
قبلاً `device` · فقط مدیر

| قدیم | جدید | معنی |
|---|---|---|
| `hash` | `phone_id` | شناسه تصادفی نصب برنامه |
| `role` | `role` | نقش: user, trusted, admin, blocked |
| `trust` | `trust_score` | اعتماد ۰ تا ۱ |
| `model` | `phone_model` | مدل گوشی |
| `first_seen` | `first_seen_at` | اولین بار |
| `last_seen` | `last_seen_at` | آخرین بار |
| `agreed` | `agreed_count` | دفعات هم‌نظری با دیگران |
| `disagreed` | `disagreed_count` | دفعات اختلاف با دیگران |

## `imported_files` — فایل‌های خروجی گوشی که وارد شده‌اند
قبلاً `import_batch` · فقط مدیر

| قدیم | جدید | معنی |
|---|---|---|
| `id` | `file_id` | شناسه |
| `file_name` | `file_name` | نام فایل |
| `sha256` | `file_sha256` | اثر انگشت فایل (هیچ فایلی دوبار وارد نمی‌شود) |
| `imported_at` | `imported_at` | زمان ورود |
| `device_hash` | `phone_id` | گوشی |
| `app_version` | `app_version` | نسخه برنامه |
| `format` | `file_format` | قالب فایل |

## `recording_sessions` — هر بار ثبت (سفر یا نقشه‌برداری)
قبلاً `session` · فقط مدیر

| قدیم | جدید | معنی |
|---|---|---|
| `id` | `session_id` | شناسه |
| `device_hash` | `phone_id` | گوشی |
| `batch_id` | `file_id` | فایلی که از آن آمده |
| `mode` | `mode` | نوع: survey (نقشه‌برداری) یا trip (سفر) |
| `started_at` | `started_at` | شروع |
| `ended_at` | `ended_at` | پایان |

## `scans` — هر اسکن ۳ ثانیه‌ای
قبلاً `scan` · فقط مدیر

| قدیم | جدید | معنی |
|---|---|---|
| `id` | `scan_id` | شناسه |
| `session_id` | `session_id` | جلسه ثبت |
| `t` | `scanned_at` | زمان |
| `motion` | `motion` | حرکت: STILL, MOVING, UNKNOWN |
| `pressure` | `air_pressure_hpa` | فشار هوا |
| `motion_level` | `motion_level` | شدت حرکت |
| `est_station_id` | `estimated_station_id` | ایستگاهی که برنامه حدس زد |
| `est_p` | `estimated_probability` | احتمال آن حدس |
| `est_line_id` | `estimated_line_id` | خط حدس‌زده |
| `gps_lat` | `gps_latitude` | عرض GPS |
| `gps_lon` | `gps_longitude` | طول GPS |
| `gps_acc` | `gps_accuracy_m` | دقت GPS (متر) |
| `gps_speed` | `gps_speed_mps` | سرعت GPS (متر بر ثانیه) |
| `gps_age_ms` | `gps_age_ms` | عمر موقعیت GPS (میلی‌ثانیه) |

## `scan_signals` — سلول‌هایی که در هر اسکن دیده شد
قبلاً `scan_cell` · فقط مدیر

| قدیم | جدید | معنی |
|---|---|---|
| `scan_id` | `scan_id` | اسکن |
| `slot` | `sim_slot` | شماره سیم‌کارت |
| `mcc` | `country_code` | کد کشور |
| `mnc` | `operator_code` | کد اپراتور |
| `rat` | `radio_type` | نوع شبکه |
| `registered` | `is_serving` | سلول سرویس‌دهنده (نه همسایه) |
| `area_code` | `area_code` | کد ناحیه |
| `cid` | `cell_id` | شناسه سلول |
| `pci` | `physical_cell_id` | شناسه فیزیکی |
| `arfcn` | `frequency_channel` | کانال فرکانس |
| `rsrp` | `signal_rsrp_dbm` | قدرت سیگنال RSRP |
| `rsrq` | `signal_rsrq_db` | کیفیت سیگنال RSRQ |

## `scan_station_labels` — ایستگاه واقعی هر اسکن (برچسب)
قبلاً `label` · فقط مدیر

| قدیم | جدید | معنی |
|---|---|---|
| `scan_id` | `scan_id` | اسکن |
| `station_id` | `station_id` | ایستگاه واقعی |
| `method` | `labelled_by` | روش برچسب: survey, confirm, sandwich |
| `confidence` | `confidence` | اطمینان |
| `line_id` | `line_id` | خط |
| `route_id` | `direction_id` | جهت |

## `station_marks` — علامت‌هایی که کاربر زد (رسیدم، بله، نه)
قبلاً `mark` · فقط مدیر

| قدیم | جدید | معنی |
|---|---|---|
| `id` | `mark_id` | شناسه |
| `session_id` | `session_id` | جلسه |
| `t` | `marked_at` | زمان |
| `station_id` | `station_id` | ایستگاه |
| `kind` | `kind` | نوع: arrived, confirm_yes, confirm_no |
| `line_id` | `line_id` | خط |

## `session_events` — رویدادهای هر جلسه (رسیدن، هشدار، ...)
قبلاً `session_event` · فقط مدیر

| قدیم | جدید | معنی |
|---|---|---|
| `id` | `event_id` | شناسه |
| `session_id` | `session_id` | جلسه |
| `t` | `happened_at` | زمان |
| `type` | `event_type` | نوع رویداد |
| `station_id` | `station_id` | ایستگاه |
| `line_id` | `line_id` | خط |
| `value` | `value` | مقدار |
| `detail` | `detail` | جزئیات |

## `phone_uploads` — داده‌های ارسالی نسخهٔ مدیریت «مترومکس مدیریت»
برنامه فقط می‌تواند ردیف اضافه کند (نه بخواند، نه پاک کند).
