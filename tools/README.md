# راهنمای ابزارهای مترومکس

## نسخهٔ ۱۶۸

- برای بازبینی بستهٔ عمومی از `python tools/apk_size.py USER.apk --before PREVIOUS.apk --user-mapping android/app/build/outputs/mapping/userRelease/mapping.txt` استفاده کنید. نگاشت باید متعلق به همان ساخت باشد. نتیجهٔ جست‌وجوی رشته‌ها به‌تنهایی حذف همهٔ مسیرهای مدیریتی را ثابت نمی‌کند.
- در حالت screens ابزار upgrade_replay.py از `--screens-dir work/security-brt-release-164-qa/screenshots` استفاده کنید تا شواهد نسخهٔ قبل جایگزین نشود.

- برای بازتولید تصمیم‌های همین نسخه از اکسل‌های اصلی، `python -X utf8 tools/brt_approved_164.py work/review-164-preview` را در یک مسیر جدید اجرا کنید. حالت معمول فقط دو اکسل می‌سازد. گزینهٔ `--apply-transfers` فقط انتقال‌های محلی APK را می‌نویسد. گزینهٔ `--generation 1798301987 1798584132` فقط در بازسازی از نسخهٔ قبلی همراه اعمال انتقال استفاده می‌شود. نگاشت لاله در brt_platforms.csv و attractions.json باید در هر دو فایل یکسان باشد.
- برای تولید خصوصی از PostgreSQL موقت، `py -3.12 tools/publish/test_ops_local.py --packages work/private-168 --minimum 168` را با pgserver، psycopg، cryptography و کلید امضای موجود اجرا کنید. خروجی باید مسیر جدید و خارج از Git باشد. فرمان سرور واقعی را تغییر نمی‌دهد.
- برای آزمون محلی بسته، `py -3.12 tools/publish/offline_deploy.py work/private-168 --local --bin work/astra-completion-qa/pgsql/bin` را با PostgreSQL دارای pgcrypto اجرا کنید. برای ارتقای آزمایشی روی شبیه‌ساز ایزوله، ابزار upgrade_replay.py اکنون `--from-code 167` را می‌پذیرد.

دستورهای بازپخش را از ریشهٔ مخزن اجرا کنید. پایتون ۳٫۱۰ به بالا، JDK 17، Android SDK و کش آمادهٔ Gradle لازم است. برای دریافت از گوشی، ADB مجاز و یک نسخهٔ JSON ذخیره‌شده با نام اصلی در Downloads لازم است. بازپخش به اینترنت، نصب برنامه یا ورود به حساب نیاز ندارد.

## بازپخش سفر

```powershell
python tools/ride_check.py --phone --latest --list
python tools/ride_check.py --phone --latest --session 0 --origin 101 --destination 5064 --strict
python tools/ride_check.py --file "D:\Recording\ride.json" --session 0 --origin 101 --destination 5064 --edition user --alarm 1
```

- دستور اول به ترتیب شمارهٔ جلسه از صفر، ساعت شروع تهران، تعداد نمونه و تعداد علامت را می‌دهد. مثال دوم برای جلسهٔ ۱۲۷۹ نمونه‌ای آزادگان به ائمه اطهار است. قبل از تکرار، شمارهٔ جلسه را بررسی کنید. اگر فایل جدیدی دارید از `--name` با نام کامل فایل به جای `--latest` استفاده کنید.
- `--phone` به‌صورت پیش‌فرض جدیدترین فایل مترومکس بر اساس زمان تغییر را می‌خواند. در صورت اتصال چند دستگاه، `--serial` لازم است. برای فایل تغییرنام‌یافته از `--file` استفاده کنید.
- بدون `--session` آخرین جلسه بر اساس زمان شروع انتخاب می‌شود، حتی اگر کوتاه باشد. اگر درخواست اولیهٔ صریح قبل از اولین ورود ثبت شده باشد، `python tools/ride_check.py --phone --latest` کافی است. در غیر این صورت شناسه‌های ایستگاه را از شبکهٔ نسخهٔ فعلی با دو گزینهٔ مبدأ و مقصد بدهید. از علامت‌ها یا آخرین تغییر مسیر برای حدس مقصد استفاده نمی‌شود.
- `--alarm` فاصلهٔ پیش‌هشدار بر حسب ایستگاه با پیش‌فرض یک است. نسخهٔ پیش‌فرض admin است. `--strict` فقط برای سفر کامل بدون انتظار تغییر مسیر است. خروجی غیرصفر یعنی اشکال اجرا، نرسیدن دقیقاً یک‌بار به مقصد، تغییر مسیر یا هشدار انحراف یا تأخیر. اختلاف علامت به‌تنهایی این آزمون را رد نمی‌کند.
- در `work/ride-replay/admin/` یا `work/ride-replay/user/` فایل‌های report.html، report.md و summary.json با هر اجرای موفق همان نسخه جایگزین می‌شوند. در صورت شکست به گزارش اجرای قبل اتکا نکنید. برای بررسی سریع فقط summary.json را بخوانید. گزارش‌ها خصوصی‌اند و زمان و شناسهٔ ایستگاه دارند. ورودی موقت پس از اجرا پاک می‌شود. هیچ فایل ضبط را وارد Git نکنید.

### تفسیر

آزمون MixedReplayTest از دیتابیس همراه اپ و زمان شروع ضبط برای بازسازی مسیر سوارشدن در مبدأ استفاده می‌کند. ترتیب نمونه‌ها، تایمرها، آنتن‌ها، GPS و فشار موجود به موتورهای واقعی تشخیص و ردیابی داده می‌شوند. در اجرای before فقط سکوی قبلی از بررسی مجازبودن تغییر مسیر پنهان می‌شود. after همان محافظ برنامه را دارد. این مقایسه اجرای باینری تاریخی نیست. در هر دو حالت تصمیم‌های ضبط‌شده صرفاً مرجع مقایسه‌اند.

در گزارش، missed به معنی علامت ورود بدون تخمین همان ایستگاه در فاصلهٔ حداکثر ۶۰ ثانیه قبل یا بعد است. علامت تکراری جدا شمرده می‌شود. arrivals رویدادهای ورود است و با تعداد علامت‌ها یکی نیست. stale تعداد GPSهای با عمر بیش از ۱۰ ثانیه است. این آزمون رفتار رابط، زنگ واقعی، انتظار برای پاسخ کاربر، سرویس اندروید، وضعیت پیش از ضبط، نقاط یادگرفته‌شدهٔ اختصاصی گوشی و خاموشی صفحه را بازسازی نمی‌کند. اگر سفر وسط ضبط تغییر دستی کرده یا ضبط از وسط سفر شروع شده است، بازه و مبدأ مناسب را جدا انتخاب کنید.

| فایل | وظیفه |
|---|---|
| ride_check.py | فرمان اصلی، انتخاب ورودی، اجرای آزمون و کنترل نتیجه |
| recording_pull.py | دریافت فقط یک فایل از Downloads با ADB |
| recording_inspect.py | بررسی قالب، ترتیب و انتخاب جلسه |
| ride_replay.py | اجرای Gradle آفلاین و کنترل تطابق تمام زمان‌های نمونه |
| ride_diagnostics.py | شمارش تغییر مسیر، خطا، رسیدن و اختلاف علامت‌ها |
| ride_compare.py | مقایسهٔ دو اجرا و تغییر مسیر واقعی ثبت‌شده |
| ride_report.py | تولید خروجی فارسی و خلاصهٔ ماشین‌خوان |
| tests/test_ride_check.py | آزمون مصنوعی ورودی و گزارش با اجرای `python -m unittest tests.test_ride_check` از tools |

## سایر اسکریپت‌های ریشهٔ tools

این فهرست راهنمای کاربرد است. بعضی ابزارها فایل تولید یا بازنویسی می‌کنند یا روی سرویس و گوشی واقعی اثر دارند. برای بازپخش هیچ‌کدام لازم نیستند.

| فایل | کاربرد |
|---|---|
| review_recording.py | خلاصهٔ قبل از ورود ضبط به داده‌های آموزشی |
| extract_window.py | جداسازی بازهٔ زمانی از ضبط |
| scan_signatures.py | بررسی آنتن‌های اصلی هر اسکن |
| flag_wrong_scans.py | شناسایی آنتن‌های باقی‌مانده از ایستگاه قبلی هنگام علامت‌گذاری |
| tap_gaps.py | فاصلهٔ زمانی علامت‌های دستی |
| simulate_labels.py | بررسی اثر تغییر علامت‌ها بر برچسب‌گذاری |
| coverage_gaps.py | یافتن ایستگاه‌های فاقد نمونه |
| coverage_report.py | پوشش ایستگاه‌ها به تفکیک اپراتور و فناوری |
| exp_signal.py | مقایسهٔ روش‌های تشخیص با سیگنال |
| gen_signal_html.py | گزارش تصویری آزمایش سیگنال |
| install_android.py | ساخت و نصب نسخه‌ها، فقط ساخت با --build-only |
| sign_android.ps1 | امضای انتشار با اطلاعات محلی مالک |
| adb_ui.py | تعامل با رابط گوشی از طریق ADB |
| unlock_phone.py | باز کردن قفل الگوی گوشی مالک برای آزمون دستگاه؛ الگو فقط در فایل محلی نادیده‌گرفته‌شده است |
| perf_phone.py | اندازه‌گیری پردازنده و فریم روی گوشی |
| battery_phone.py | نمونهٔ مصرف منابع روی یک دستگاه نام‌برده؛ اگر USB وصل باشد درصد باتری را معتبر نمی‌داند. `--gps-totals` جمع تاریخی درخواست GPS را بدون تغییر تنظیم گوشی می‌نویسد |

| register_passenger.py | ثبت مسافر توسط مالک در محیط خصوصی |
| db_quota.py | گزارش خواندنی حجم پایگاه آنلاین |
| db_doc_data.py | متن توضیح جدول‌ها و ستون‌ها |
| gen_db_html.py | نمودار ساختار دیتابیس |
| gen_access_html.py | نمودار نقش‌ها و دسترسی‌ها |
| gen_karaj_seed.py | تولید دادهٔ پایهٔ خطوط کرج |
| fill_tracks.py | تکمیل بخش‌های فاقد هندسهٔ مسیر |
| guide_workbook.py | تبدیل کاربرگ مکان‌ها به راهنمای ایستگاه |
| inline_names.py | تبدیل ارجاع کامل نام‌های Kotlin به import |
| avatars_build.py | تولید تصویر و فهرست آواتار |
| line_medals_build.py | تولید تصاویر مدال خطوط |
| medals_build.py | تبدیل مدال‌های رتبه از SVG |
| poi_icons.py | تولید آیکون دسته‌های مکان |
| gen_voices.py | ساخت فایل‌های صوتی آفلاین |
| tour_scenes_build.py | ساخت تصاویر معرفی برنامه |
| check_localization.py | پوشش کلیدهای انگلیسی، متن خالی، جای‌نگهدار، جمع و فارسی باقی‌مانده در values-en |
| test_check_localization.py | آزمون ابزار بومی‌سازی با منبع موقت؛ ورودی نامعتبر باید خروج غیرصفر بدهد |
| check_english_data.py | نام انگلیسی ایستگاه و مسیر در seed، و فیلدهای انگلیسی راهنما و داستان |
| test_check_english_data.py | آزمون ابزار دادهٔ انگلیسی؛ نام خالی یا فارسی باید خروج غیرصفر بدهد |
| check_station_export.py | ایستگاه seed در برابر فیلتر خروجی اپ؛ ایستگاه BRT بدون مسیر عمداً بیرون می‌ماند |
| test_check_station_export.py | آزمون طبقه‌بندی خروجی؛ ۵۲۴۰ نباید در metro.db باشد و ۵۲۳۹ باید باشد |
| audit_english_names.py | گزارش معنایی نام انگلیسی ایستگاه‌ها در work/debug9-english-final (منبع نام نیست) |
| audit_english_guide.py | گزارش معنایی انگلیسی راهنما، خدمت و داستان در work/debug9-english-final (منبع نام نیست) |
| check_map_english.py | پوشش انگلیسی برچسب نقشه در برابر جدول map_place_english.csv |
| test_check_map_english.py | آزمون پوشش نقشه؛ برچسب ناقص باید خروج غیرصفر بدهد |
| reference_dry_run.py | پیش‌نمایش محلی بستهٔ مرجع بدون شبکه و بدون --yes |

## زیرپوشه‌ها

- sim/gate.py برای بررسی‌های یکپارچه، sim/chaos_phone.py برای اختلال عمدی گوشی آزمایش و sim/journal_size.py برای برآورد حجم ثبت است.
- official/convert_timetables.py و official/excel_timetable.py برنامهٔ حرکت و کاربرگ زمان را تبدیل می‌کنند.
- metro_tools بستهٔ پردازش شبکه، نقشه، زمان‌بندی و ورود ضبط است. راهنمای فرمان‌ها را از tools با `python -m metro_tools --help` ببینید.
- publish ابزارهای انتشار، مهاجرت، حساب، پشتیبان‌گیری و پایگاه آنلاین را نگه می‌دارد. اجرای آن‌ها نیازمند رعایت مجوزهای پروژه است.
- tests مجموعهٔ آزمون‌هاست. آزمون محدود بازپخش به پایگاه واقعی یا دستگاه وصل نمی‌شود.

## کنترل مرجع و عملکرد

از ریشهٔ مخزن در PowerShell اجرا کنید. [ترتیب عملیات و محدودیت‌ها](../docs/astra-final/README.md) را بخوانید. PostgreSQL محلی به pgserver و psycopg در Python 3.12 نیاز دارد.

```powershell
python tools/brt_transfer_import.py --apk-only
py -3.12 tools/publish/test_ops_local.py
py -3.12 tools/publish/with_password.py catalog_archive.py --backup --bin $PgBin
# آرشیو کامل PostgreSQL به علاوهٔ آرشیو مستقل مترومکس از یک snapshot
py -3.12 tools/publish/with_password.py catalog_archive.py --backup --full --bin $PgBin
py -3.12 tools/publish/catalog_archive.py --verify $ArchiveFolder --bin $PgBin
py -3.12 tools/publish/catalog_archive.py --verify $ArchiveFolder --bin $PgBin --rehearse
py -3.12 tools/publish/with_password.py ops_snapshot.py --live
py -3.12 tools/publish/import_ops.py --live --review-xlsx work/Metro-BRT-v3.xlsx
python tools/apk_size.py android/app/build/outputs/apk/user/release/app-user-release-unsigned.apk
python tools/apk_size.py $NewApk --before $OldApk
python tools/perf_phone.py --adb "$env:ANDROID_HOME/platform-tools/adb.exe" --serial $Serial --scenario map-idle --runs 3 --seconds 15
Push-Location tools
python -m unittest tests.test_astra_tools tests.test_brt_transfer_import tests.test_brt tests.test_pipeline tests.test_catalog_projection.CatalogTests.test_mobile_projection tests.test_catalog_projection.CatalogTests.test_digest_binds_each_part_and_version
Pop-Location
```

برای هر نوبت فقط یکی از دو فرمان backup را اجرا کنید. در حالت --full فایل database.dump خروجی بدون فیلتر شِما از همان پایگاه است. فایل‌های واقعی Object Storage و نقش‌های سراسری خوشه در آن نیستند. فرمان --verify هش و خوانایی همهٔ ورودی‌های این فایل را کنترل می‌کند و catalog.dump را در PostgreSQL موقت بازیابی و ستون‌ها، تعداد و هش داده‌های برنامه را مقایسه می‌کند. پوشهٔ خصوصی backup/supabase-* را منتشر نکنید.

- فرمان اکسل فقط با دارایی‌های اپ تطبیق می‌دهد. آزمون عضویت و جهت در test_brt_transfer_import است. فرمان test_ops_local از آخرین پشتیبان با پوشهٔ mm_reference استفاده می‌کند و دو PostgreSQL موقت را به ترتیب می‌سازد. مسیر مشخص را با `--backup` بدهید.
- در مأموریت دارای مجوز، فقط واسط امن with_password را برای اتصال به سرور اجرا کنید. PgBin مسیر مطلق bin نسخهٔ هم‌نسل PostgreSQL سرور است. مسیر چاپ‌شدهٔ آرشیو خصوصی را در متغیر ArchiveFolder بگذارید. verify فقط کلاستر موقت می‌سازد. برای پیش‌نمایش ورود کامل از منابع خصوصی، در محیط مجاز به خواندن seed از `py -3.12 tools/publish/import_ops.py --live` استفاده می‌شود. هیچ‌یک از فرمان‌های بالا انتشار عمومی انجام نمی‌دهد.
- متغیرهای NewApk و OldApk مسیر دو ساخت یک ویرایش و نوع یکسان هستند. اختلاف کل شامل سربار ZIP و همهٔ فایل‌هاست. جمع دسته‌های گزارش‌شده فقط محتوای غیرصوتی را پوشش می‌دهد.
- برای سنجش، Serial را از ADB بگیرید. برنامهٔ Debug را از قبل در وضعیت موردنظر بگذارید. در حالت پیش‌فرض فرمان فقط پنجرهٔ اندازه‌گیری gfxinfo را بازنشانی می‌کند. برای آزمون حرکت روی نقشهٔ باز با عرض ۷۲۰ پیکسل، گزینهٔ `--pan` را اضافه کنید. فرمان شش حرکت افقی در هر نوبت انجام می‌دهد. در دستگاه‌های دیگر حرکت را دستی انجام دهید. برای مدیریت `--admin` بدهید. خروجی JSON بدون شناسهٔ دستگاه است. دسترسی به شمارندهٔ پردازنده در بعضی گوشی‌ها محدود است.

### بازیابی و تحویل خصوصی

برای فرمان‌های واسط، مسیر فایل‌ها را مطلق بدهید. آرشیو شامل public، metromax_private، mm_ops و mm_reference است. فقط شناسه‌های خارجی لازم برای کلیدهای ارجاعی auth.users ذخیره می‌شوند. آرشیو را خصوصی نگه دارید. بازیابی روی خوشهٔ موقت نوع، تعداد و هش ردیف‌ها را کنترل می‌کند. گزینهٔ `--rehearse` مهاجرت و درج نسخه را روی همان کپی تمرین می‌کند. نتیجهٔ تمرین محلی مجوز اعمال نیست.

```powershell
py -3.12 tools/publish/with_password.py inspect_reference_status.py
py -3.12 tools/publish/with_password.py upgrade_ops.py --archive $ArchiveFolder
py -3.12 tools/publish/with_password.py import_ops.py --live --review-xlsx $Workbook
py -3.12 tools/publish/with_password.py asset_packages.py --revision $Revision --version $Sequence --min-app 162 --output $PrivateFolder
python tools/test_asset_delivery.py --serial $DisposableEmulator "$PrivateFolder/guide@stories.json.mma"
python tools/brt_transfer_import.py --apk-only --estimates $NewWorkbook
python tools/apk_size.py $NewApk --before $OldApk --lossless-scenes $NewFolder
```

- اجرای upgrade_ops بدون گزینهٔ اعمال در پایان تراکنش برمی‌گردد. فقط پس از بازیابی موفق، بررسی پیش‌نمایش و مجوز تغییر خصوصی، همان فرمان را با `--apply $Plan` و هش پیش‌نمایش همان آرشیو اجرا کنید. تغییر وضعیت، مغایرت شبکه یا تفاوت رکوردهای مکمل عملیات را متوقف می‌کند. این ابزار برای مهاجرت اولیه است. تولید بعدی با ops_snapshot از خود سرور انجام می‌شود.
- برای یکسان ماندن gzip، Python 3.12 ویندوز با zlib 1.3.1 و cryptography را برای ساخت و کنترل به کار ببرید. خروجی شامل شبکه و مکمل‌های مستقل با امضای Ed25519 است. شمارهٔ بسته باید افزایشی باشد. بدون output فقط پیش‌نمایش ساخته می‌شود. کلید امضا خارج از پروژه باقی می‌ماند. برای تحویل خصوصی Debug، فقط فایل تغییرکرده را پس از تکمیل انتقال با نام تولیدشده در cache/reference-inbox برنامه قرار دهید. ورود هنگام شروع، استفاده در اجرای بعدی و نگهداری نسخهٔ سالم قبلی انجام می‌شود. ابزار آزمون فقط برای شبیه‌ساز موقت با APK آزمون مسافر است.
- برآورد اکسل از فاصلهٔ مستقیم است و تصمیم مالک را عوض نمی‌کند. گزینهٔ تصویر صرفاً فایل‌های کوچک‌تر با پیکسل‌های یکسان را در پوشهٔ جدید تولید می‌کند. جایگزینی خودکار انجام نمی‌شود.

### فعال‌سازی آفلاین Release

- برای آزمون محلی رابط دریافت قطعه‌ای، `python tools/publish/test_offline_delivery_local.py` را با pgserver و psycopg اجرا کنید. این فرمان سرور واقعی را تغییر نمی‌دهد.
- `python tools/publish/offline_files.py <folder>` مجموعهٔ ۱۷ فایل امضاشده را با کلید عمومی برنامه بررسی می‌کند. فایل‌ها و index باید در پوشهٔ خصوصی و خارج از Git بمانند.
- `python tools/check_release_assets.py <user.apk> <admin.apk>` حضور فایل‌های پایه یا کپی یکسان آن‌ها در Release را بررسی می‌کند.
- اسکریپت `tools/publish/offline_delivery.sql` فقط برای استقرار با مجوز جداگانه است. پیش از توزیع Release، پس از پشتیبان‌گیری و آزمایش روی کپی، تابع verified_offline_chunk و جدول خصوصی آن باید مستقر شوند. در تراکنش انتشار مجاز، تابع پایتون `offline_files.provision(cur, folder)` را برای مجموعهٔ امضاشدهٔ همان شبکه پیش از ثبت بسته شبکه فراخوانی کنید. در صورت شکست کل تراکنش را برگردانید. هر نسخهٔ شبکه یک مجموعه ثابت دارد. برای تغییر مکمل‌ها نسخهٔ شبکه را افزایش دهید. نسخه‌هایی که اپ ممکن است از verified_reference بگیرد باید هر ۱۶ مکمل سازگار را داشته باشند.
- نصب تازه و اولین ارتقا از نسخهٔ فاقد فایل‌های رمزدار، یک بار اینترنت لازم دارند. هر قطع دانلود فقط باعث تکرار فایل ناتمام می‌شود. در راه‌اندازی بعدی فایل‌های محلی با Keystore و امضا کنترل می‌شوند. در صورت از دست رفتن کلید یا خرابی فایل باید دوباره دریافت شود. Debug همچنان داده‌های آزمایشی محلی دارد و برای توزیع مناسب نیست.

## Private offline probe and CPU sampling

Use JDK 17 and a fresh disposable emulator only. Run `powershell -File tools/offline_qa/build.ps1`
from the root. This Gradle init script applies the probe only to the isolated User Release build.
Install `work/brt-offline-performance-final/probe/outputs/apk/user/release/app-user-release.apk`
with `adb -s emulator-5592 install <apk>` on the chosen offline emulator, then run
`python tools/offline_qa/run.py --serial emulator-5592 work/astra-completion-qa/packages`.
Substitute the emulator serial and local signed package folder. Keep the emulator disconnected
from outside networks. The loopback server uses adb reverse on 18762 for the first pass only.
Never distribute the probe, temporary keystore or private fixtures. Cold start runs without the tunnel.

Add `--profile` to `python tools/perf_phone.py --serial SERIAL --runs 3 --seconds 15`
to compare CPU milliseconds for surviving threads. Use `--trace --seconds 6` separately
for a short filtered atrace summary. Scheduler wakeups are not device wakeups or energy measurements.

## حافظه، بازبینی سکو و نسل‌های امضاشده
- روی گوشی تست Honor با رابط فارسی ۷۲۰ پیکسلی، نقشهٔ زندهٔ Debug مسافر و بدون سفر از `python tools/perf_phone.py --serial SERIAL --scenario memory --cycles 30` استفاده کنید. در طول آزمون از گوشی استفاده نکنید. خروجی هر چرخه یک خط JSON است. در صورت توقف، صفحه و فرایند را پیش از ادامه بررسی کنید. برای مقایسهٔ CPU از اجرای مستقل `--profile --pan --seconds 15 --runs 3` با وضعیت ART یکسان استفاده کنید.
- `python tools/art_summary.py PRIVATE.trace` برای فایل ART v3 غیرجریانی با ساعت dual و نمونه‌برداری am profile start --sampling 5000 است. خروجی شامل زمان تقریبی نخ اصلی به میکروثانیه است. فقط روی دستگاه مجاز و فرایند آزمایشی کار کنید. فایل خام خارج Git بماند.
- برای جمع تاریخی درخواست GPS بدون تغییر تنظیم گوشی: `python tools/battery_phone.py --serial SERIAL --scenario gps --gps-totals`. نمونهٔ یک وضعیت با `--scenario NAME --seconds 60` و برای مدیریت `--admin`. درصد باتری وقتی USB وصل است معتبر نیست.
- `python tools/alarm_phone.py --serial SERIAL` فقط روی Honor مجاز، با صفحهٔ خاموش، بدون سفر، با APK تست مسافر و بدون ویبرهٔ دیگر اجرا شود. پس از مشاهدهٔ ویبرهٔ اولیه، ۵، ۱۵ و ۳۰ ثانیه پس از زمان مورد انتظار توقف کنترلر، وضعیت سیستم خوانده می‌شود.
- `python tools/brt_platform_review.py work/memory-offline-final-qa/BRT-Platform-Review.xlsx` با openpyxl و ورودی فقط‌خواندنی Android اجرا می‌شود. برای حفظ تصمیم مالک حتماً نام تازه بدهید. فاصله مستقیم است.
- برای آزمایش دو نسل، ابتدا `python tools/offline_qa/generations.py work/astra-completion-qa/packages work/memory-offline-final-qa/sets` را با مسیر خروجی جدید اجرا کنید. کلید خصوصی موقت تنها در حافظه است. سپس در Windows با JDK 17 از `powershell -File tools/offline_qa/build.ps1 -Generations work/memory-offline-final-qa/sets` استفاده کنید. ماژول تست در work شامل junction به منابع اصلی است. این مسیرها را بازگشتی پاک نکنید. APK آزمایشی را طبق راهنمای بالا فقط روی AVD تازه، ایزوله و بدون شبکه نصب کنید. `python tools/offline_qa/run.py --serial emulator-5592 work/memory-offline-final-qa/sets` به عمد هر دو پایگاه خصوصی آزمایش را خراب می‌کند. روی AVD دارای اطلاعات قبلی اجرا نشود. گزینهٔ `--restart` را در یک اجرای مستقل فقط روی AVD یک‌بارمصرف با پیشوند MetroMax_OfflineQA_ به کار ببرید. پس از راه‌اندازی دوباره، وقفهٔ فرایند و حذف کلید آزمایشی مختص بستهٔ offlineqa را می‌آزماید.
- `python tools/publish/offline_deploy.py PACKAGES` فقط اعتبارسنجی محلی می‌کند. گزینهٔ `--local --bin work/astra-completion-qa/pgsql/bin` با pgserver و psycopg و cryptography و ابزار کامل PostgreSQL دارای pgcrypto و uuid-ossp، آرشیو، بازیابی، نصب و بازگردانی را در PostgreSQL موقت می‌آزماید. `--verify-archive ARCHIVE` فقط برای آرشیو مورد اعتماد catalog_archive است. جزئیات استقرار و مجوزها در work/memory-offline-final-qa/DEPLOYMENT.md هستند.

### ارتقای آزمایشی نشست و بازپخش سرویس
فقط شبیه‌ساز یک‌بارمصرف API 36 با نام MetroAudit161B و بدون حساب واقعی. پیش از نصب، حالت پرواز را فعال و Wi-Fi و دیتای شبیه‌ساز را خاموش کنید. نبود شبکهٔ پیش‌فرض را با dumpsys connectivity تأیید کنید. هیچ‌گاه این محیط را آنلاین نکنید. هر دو Debug آرشیوی 164 را نصب کنید. از android با Gradle کارهای assembleUserDebug، assembleAdminDebug، assembleUserDebugAndroidTest و assembleAdminDebugAndroidTest را اجرا کنید. سپس از ریشه:

    python tools/upgrade_replay.py --serial emulator-5586 seed
    python tools/upgrade_replay.py --serial emulator-5586 upgrade
    python tools/upgrade_replay.py --serial emulator-5586 verify
    python tools/upgrade_replay.py --serial emulator-5586 replay
    python tools/upgrade_replay.py --serial emulator-5586 service --edition admin

برای بوت سرد، هر دو بسته را در همان شبیه‌ساز متوقف کنید، شبیه‌ساز را بدون Snapshot و با همان دیسک باز کنید و پس از تأیید قطع شبکه verify را تکرار کنید. seed نشست مصنوعی محلی می‌سازد. upgrade با install -r ساخت 165 را نصب می‌کند. replay مالکیت گیرنده و شمارنده‌ها را می‌آزماید. service سرویس واقعی مدیریت را بدون برنامهٔ سفر اجرا می‌کند. این دو مرحله مجوزهای آزمایش را فقط در شبیه‌ساز تغییر می‌دهند. این ابزار ورود آنلاین یا سفر میدانی را تأیید نمی‌کند.

### پایش اختیاری Firebase
توضیح ساده برای مالک در `tools/firebase/README.md` است. اتصال بدون کنسول وب در `tools/firebase/CONNECT.md` و `python tools/firebase/connect.py probe` است. شناسه‌ها و اطلاعات ورود محلی در `tools/firebase/credentials.json` می‌مانند و در Git نمی‌روند.
حالت عادی `metroFirebase=enabled` است. برای ساخت مستقل بدون وابستگی و تنظیمات Firebase از `-PmetroFirebase=off` استفاده کنید. روشن و خاموش بودن ارسال در ساخت وصل‌شده با ردیف `firebase_reports` در `base_setting` است؛ مقدار توافق‌شده `1` است و کاربر کلیدی در تنظیمات نمی‌بیند. برای آزمون محلی روی شبیه‌ساز جدید MetroMonitorQA، حالت پرواز را فعال و Wi-Fi و داده را غیرفعال کنید. از داخل android با JDK 17 اجرا کنید. پس از تأمین وابستگی‌ها از --offline استفاده کنید.

    .\gradlew.bat --max-workers=1 -PmetroFirebase=check :app:assembleUserDebug :app:assembleAdminDebug :app:assembleUserDebugAndroidTest :app:assembleAdminDebugAndroidTest :app:testUserDebugUnitTest --tests "*ReportPrivacyTest" :app:testAdminDebugUnitTest --tests "*ReportPrivacyTest"

ابتدا بدون تنظیمات، سپس با افزودن `-PmetroLocalFixture=true` به همین فرمان تست کنید. دومی فقط برای Debug آزمایشی است، مقادیر مصنوعی دارد و مجوز اینترنت را حذف می‌کند. خروجی check قابل انتشار نیست. APK برنامه و androidTest متناظر را با adb -s و install -r فقط روی شبیه‌ساز مستقل نصب کنید. برای مدیریت، بسته را با ir.metromax.admin.debug.test جایگزین کنید.

    adb -s emulator-5590 shell am instrument -w -e class ir.metromax.monitoring.ConsentTest ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner

برای مقایسهٔ اجرا، APK مسافر check بدون تنظیمات را پیش از ساخت عادی در مسیر خصوصی نگه دارید. از ریشه روی شبیه‌ساز مجزا اجرا کنید. این ابزار از perf_phone استفاده می‌کند و پیش از هر نصب، نام شبیه‌ساز و قطع شبکه را بررسی می‌کند.

    python tools/firebase_benchmark.py --serial emulator-5590 --off android/app/build/outputs/apk/user/debug/app-user-debug.apk --check work/battery-login-161-qa/sdk-check.apk --runs 3

ساخت عادی به پیکربندی مشترک چهار شناسه در android/app/google-services.json نیاز دارد. کلید خصوصی یا حساب سرویس برای ساخت برنامه لازم نیست. شناسه‌های مسافر و مدیریت ir.metromax و ir.metromax.admin و برای Debug با پسوند .debug هستند. فایل پیکربندی را وارد Git نکنید.

### Firebase 166
`python tools/publish/with_password.py firebase_setting.py` checks the switch and snapshot read-only. Only with separate approval, `--create-24` inserts the missing row if slot 24 is free. Never updates an existing value. No schema deployment.

برای آزمون ارتقای آفلاین ۱۶۵ به ۱۶۶ در MetroAudit161B از `python tools/upgrade_replay.py --serial emulator-5590 --from-code 165 upgrade` و سپس `verify` استفاده کنید. فقط با نشست ساختگی از قبل آماده و بدون شبکه.

پیش‌بررسی فقط خواندنی شبکه و نقش‌ها با مسیر مطلق بسته‌ها از طریق `python tools/publish/with_password.py offline_deploy.py ABSOLUTE_PACKAGES_PATH --inspect-live`. گزینهٔ `-PmetroUploadMapping=166` فقط برای ساخت مجاز نسخهٔ ۱۶۶ است.

`python tools/firebase_snapshot.py --serial SERIAL` reads only public base_settings preferences of both Debug apps. Output is UTC receipt time and validated switch.

برای نسخه ۱۶۶ با مجوز بارگذاری از `python tools/install_android.py --release --build-only --upload-mapping 166` استفاده کنید. اجرای جداگانهٔ وظیفهٔ آپلود می‌تواند شناسهٔ دیگری تولید کند. نگاشت خصوصی بر اساس هش APK در پوشهٔ نادیده‌گرفته‌شده ذخیره می‌شود.

فقط با مجوز ارسال گزارش و پیش از ورود حساب شخصی روی AVD اختصاصی MetroOnline166، نسخه Debug مسافر ۱۶۶ و APK تست متناظر را بسازید و اولی را روی AVD نصب کنید. دستور `python tools/firebase_probe.py --serial emulator-5592 --synthetic` عمداً فرایند تست را می‌بندد. دریافت در کنسول جدا بررسی شود.

پس از مرحله lostKey روی AVD یک‌بارمصرف MetroMax_OfflineQA_ بدون شبکه از `python tools/offline_qa/run.py --serial emulator-5594 work/memory-offline-final-qa/sets --recover` استفاده کنید. فقط نسل آزمایشی B را دوباره می‌گیرد و سپس بدون تونل می‌خواند.

برای آزمون قطع در مرز ثبت پایگاه، روی AVD تازهٔ مخصوص و ایزوله با APK آزمایشی ساخته‌شده با build.ps1 و Generations از گزینهٔ `--edges` به جای `--recover` استفاده کنید. فقط کلید بسته offlineqa حذف می‌شود.
برای تحویل جدید فقط با مجوز مستقل همان نسخه، عدد گزینهٔ --upload-mapping را برابر versionCode فعلی Gradle قرار دهید. حالت عادی آپلود ندارد.
برای تطبیق فقط‌خواندنی محتوای شبکه و هش تمام مکمل‌های امضاشده با خروجی mm_ops، گزینهٔ --compare-ops را همراه --inspect-live به offline_deploy.py بدهید. نتیجهٔ staged مستقل از انطباق اشاره‌گر عمومی است.
برای آزمون ارتقای آفلاین ۱۶۶ به ۱۶۷ روی MetroAudit167 تازه و بدون شبکه، پس از نصب هر دو Debug قبلی از tools/upgrade_replay.py --serial emulator-5594 --from-code 166 با مراحل seed، upgrade و verify استفاده کنید.
مرحلهٔ screens در upgrade_replay.py خروجی فارسی و انگلیسی صفحه‌های آزمون نسخه و درباره را روی شبیه‌ساز آفلاین می‌گیرد. قبل از آن runner مربوط به Debug جدید را نصب کنید.
آزمون جداگانه با مجوز ورود به حساب واقعی فقط در MetroLogin167 با python tools/account_upgrade.py --serial emulator-5592 --edition user و مرحلهٔ prepare، login و save انجام می‌شود. سپس با شبکهٔ قطع‌شده upgrade و offline و پس از اتصال online را اجرا کنید. برای مدیریت admin را انتخاب کنید. ورود دستگاه قبلی را باطل می‌کند. رمز از account_test.txt مستقیماً از طریق FIFO خصوصی به runner می‌رسد.
برای آزمون چهارحالتهٔ محلی از tools/firebase/benchmark.ps1 و سپس python tools/firebase_benchmark.py --serial emulator-5590 --off work/release-readiness-163-qa/bench-off.apk --check work/release-readiness-163-qa/bench-check.apk --four --runs 3 استفاده کنید. فقط MetroMonitorQA در حالت هواپیما. در حالت crash ثبت Performance و تریس دستی خاموش است، ولی کتابخانه در فایل هست. APK آزمایشی قابل توزیع نیست.

## بازتولید BRT و تمرین تحویل ۱۶۹

از پوشه tools با Python 3.12 و وابستگی‌های تولید راهنما، فرمان زیر دو بازتولید موقت و کنترل کاتالوگ را اجرا می‌کند.

    python -m unittest tests.test_brt_regeneration tests.test_brt_transfer_import tests.test_catalog_projection

تصمیم‌های سکو در metro_tools/brt/approved.py و ردیف‌های انتقال در metro_tools/brt/approved_transfers.csv نگهداری می‌شوند. داده‌های seed قدیمی تاریخچه‌اند. write_brt_platforms.py فایل سکوها را می‌سازد. brt_transfer_import.py با --xlsx در حالت عادی پیش‌نمایش است و با --apply فقط پس از تأیید تصمیم‌ها، فایل عملیاتی و خروجی برنامه را همراه با نسخهٔ پشتیبان تغییر می‌دهد. brt_approved_164.py برای بازسازی اسناد تاریخی است. برای آزمون ارتقای آفلاین از upgrade_replay.py با --from-code 168 روی شبیه‌ساز آزمایش استفاده کنید.

از ریشهٔ مخزن، پس از تهیهٔ پشتیبان کامل و ساخت بسته‌های امضاشده در پوشهٔ خصوصی، تمرین زیر روی PostgreSQL موقت اجرا و تراکنش نهایی لغو می‌شود.

    py -3.12 tools/publish/offline_deploy.py PACKAGES --verify-archive ARCHIVE --bin PG_BIN --rehearse-release

این تمرین ویژهٔ نخستین نصب سرویس قطعه‌های آفلاین روی ساختار عملیاتی موجود است. حالت پیش‌فرض فقط فایل‌ها را می‌سنجد. --apply-reviewed به مجوز مستقل مالک، هش برنامهٔ تمرین‌شده، مسیر مطلق همان بسته و پشتیبان تأییدشده و واسط with_password.py نیاز دارد. به دلیل فعال شدن نسخه از طریق reference_bundle، هرگز درج بسته و فعال‌سازی را در دو تراکنش جدا انجام ندهید. پس از قطع اتصال هنگام ثبت، نخست با --inspect-live و --compare-ops وضعیت را فقط بخوانید.

### آزمون مجاز مهمان روی سرور واقعی

در PowerShell با JDK 17، ابزار tools/offline_qa/build.ps1 -LiveProbe بستهٔ آزمایشی مستقل و کوچک‌شده با پسوند offlineqa و امضای موقت می‌سازد. آن را هم‌زمان با ساخت عمومی اجرا نکنید. روی کپی یک‌بارمصرف MetroAudit167 بدون حساب شخصی نصب کنید. هر بار ساخت کلید آزمایشی جدید دارد. ابزار به گوشی فیزیکی متصل نمی‌شود. آزمون online نشست واقعی مهمان می‌سازد و نیاز به مجوز دارد. فقط برای ثبت مهمان پسوند آزمایش از شناسهٔ ویرایش حذف می‌شود. هیچ تغییر در کلید امضای داده یا سیاست Release اصلی ایجاد نمی‌شود.

    py -3.12 tools/offline_qa/run.py --serial emulator-5582 --live online PACKAGES
    py -3.12 tools/offline_qa/run.py --serial emulator-5582 --live cold PACKAGES

پیش از cold شبکه را روی شبیه‌ساز قطع کنید. PACKAGES پوشهٔ بستهٔ امضاشدهٔ فعال است. پس از راه‌اندازی منتظر آماده‌شدن کامل سرویس‌ها بمانید. سنجش اندازه‌های خصوصی فقط در AVD با دسترسی آزمایشگاهی ممکن است.
### بررسی مجوزهای نسخه ۱۷۱ و ارتقای حساب

- برای تمرین روی کپی از پشتیبان معتبر و با PostgreSQL هم‌نسخه از ریشهٔ مخزن اجرا کنید
  `py -3.12 tools/publish/check_legacy_access.py $ArchiveFolder --bin $PgBin`.
  ابزار فقط در کلاستر موقت، نوع ستون، شمار و هش رکوردها را تطبیق می‌دهد و سپس محدودیت نقش‌ها،
  مجوز ارسال مالک، رد مهمان و حساب دیگر و تکرار ارسال را می‌آزماید. تغییرات آزمایشی برگشت داده می‌شوند.
- `restrict_legacy.sql` دسترسی‌های اضافی ۱۳ جدول را محدود می‌کند.
  `recording_access.sql` درج مستقیم را می‌بندد. استقرار واقعی به تأیید مستقل، پشتیبان تازه
  و ثبت شناسهٔ حساب تأییدشدهٔ مالک در همان تراکنش نیاز دارد. قبل از آن نسخهٔ جدید مدیریت
  فایل‌ها را در صف محلی نگه می‌دارد. پس از استقرار، ارسال نسخه‌های قدیمی مدیریت متوقف می‌شود.
- `py -3.12 tools/publish/with_password.py recording_rollout.py` به‌صورت پیش‌فرض فقط وضعیت
  را می‌خواند. شناسهٔ عددی حساب تأییدشدهٔ مالک از ورودی استاندارد خوانده می‌شود و نباید در آرگومان،
  گزارش یا Git درج شود. فقط با تأیید جداگانهٔ استقرار و پس از موفقیت تمرین روی همان پشتیبان،
  گزینهٔ `--apply-verified-archive $ArchiveFolder` تغییرها را در یک تراکنش اجرا می‌کند.
  در صورت اختلال پس از ثبت، ابتدا اجرای تابع را محدود و فایل‌ها را در صف محلی حفظ کنید.
  بازکردن مجدد درج ناشناس یا بازگرداندن مجوز حذف همهٔ ردیف‌ها توصیه نمی‌شود.
- آزمون آنلاین فقط با مجوز ورود به حساب مستقل یا پذیرش خروج دستگاه قبلی اجرا شود.
  در شبیه‌ساز موقت و خالی MetroLogin171 فرمان
  `python tools/account_upgrade.py --from-code 170 --serial emulator-5588 --edition user prepare`
  را با مراحل prepare، login، سپس پس از همگام‌سازی save و baseline در اتصال آنلاین، upgrade و offline در قطع اتصال و online پس از
  اتصال دوباره اجرا کنید. برای مدیریت edition را admin بگذارید. فایل محلی account_test.txt
  باید خارج از Git باشد. APKهای قبلی Debug از dist و APKهای جدید و آزمون از خروجی Gradle خوانده می‌شوند.
  آزمون محلی بدون ورود واقعی با `tools/upgrade_replay.py --from-code 170` در شبیه‌ساز مجزای آفلاین انجام می‌شود.

### کنترل انتشار ۱۷۲

- بررسی فقط‌خواندنی با `py -3.12 tools/publish/with_password.py recording_rollout.py --review` انجام می‌شود.
- آزمون `check_legacy_access.py` اکنون ایجاد تازه، مهاجرت تکراری، مجوز قبل از ارسال و تأیید نهایی را روی کپی مستقل بررسی می‌کند.
- برای آزمون آنلاین ۱۷۱ به ۱۷۲ از MetroLogin172 و `account_upgrade.py --from-code 171` با همان ترتیب مرحله‌های قبلی استفاده کنید.
- فرمان انتشار سایت در `website/tools/publish_arvan.py` پیش از ارسال، نسخه و کد APK امضاشده را با `website/RELEASE_FLOOR` مقایسه می‌کند. کف اولیه ساخت ۱۷۱ است. پس از انتشار موفق تغییر این فایل را در مخزن نگه دارید و انتشارها را از یک نسخهٔ هماهنگ و بدون اجرای هم‌زمان انجام دهید. ساخت محلی این رکورد را تغییر نمی‌دهد.
گزینهٔ `--preflight-only` ابزار recording_rollout.py همراه `--apply-verified-archive PATH` فقط برای افزودن اولیهٔ recording_allowed با پشتیبان بازیابی‌شده و مجوز مستقل مالک است. اگر تابع موجود باشد متوقف می‌شود. برای بررسی معمول فقط از `--review` استفاده کنید.

## آزمون سفر، شبکه، چت و به‌روزرسانی ساخت ۱۸۲

[راهنمای metro_qa](metro_qa/README.md) را بخوانید. از ریشه مخزن با `python tools/metro_qa/run.py --preflight` شروع کنید. حالت پیش‌فرض آزمون‌های گوشی را بدون اپراتور اجرا نمی‌کند. داده‌های خام گوشی در گزارش ذخیره نمی‌شوند.

برای انتشار مستقیم مسافر، ابتدا یک APK رسمی امضاشده را با website/tools/prepare_download.py آماده کنید. فایل ZIP ورودی به‌روزرسانی داخلی نیست. `python website/tools/update_manifest.py --dry-run` فقط فرادادهٔ محلی را نشان می‌دهد. پس از مجوز صریح انتشار، --publish سایت را منتشر، بایت‌های APK را از مخزن و HTTPS بررسی و سپس update.json را منتشر می‌کند. --verify بررسی عمومی بدون نوشتن است. کش CDN ممکن است تا زمان انقضا مانع تأیید شود. در این صورت تنظیم را تغییر ندهید. انتشار سایت و تنظیم دیتابیس تراکنش مشترک ندارند.

ابزار `python tools/publish/update_release.py --apk FILE --expected missing --dry-run` از نام فایل هش‌دار مسیر site/download استفاده می‌کند. برای تغییر بعدی، به‌جای missing مقدار قبلی بررسی‌شده را بدهید. فقط بعد از مجوز جدا، پشتیبان تازه و تأیید بازیابی، گزینه‌های --update-base-setting و --backup-restored مجازند. ابزار ابتدا محتوای عمومی را دوباره بررسی می‌کند. اتصال فقط با SUPABASE_PASSWORD و verify-full است. --rollback برای بازگرداندن تنظیم به نسخهٔ معتبر پیشین پس از بازگرداندن دستی فایل و Manifest سایت است. این کار برنامه‌های نصب‌شده را Downgrade نمی‌کند. برای برگشت اولین درج به وضعیت نبود کلید، SQL مجزای تأییدشده لازم است.


### آزمون‌های تکمیلی ساخت ۱۸۲
برای سفر بدون کابل، آزمون چت دو نشست، بازیابی، ارسال مصنوعی Android، ارتقای دو نسخهٔ آزمایشی و پیش‌نمایش مستقل سایت، [راهنمای metro_qa](metro_qa/README.md) را ببینید.

### دریافت اولیهٔ دو Release از طریق USB
اگر API روی رایانه در دسترس است و روی گوشی نیست، پس از انتخاب زبان و شهر در هر دو نسخه، با اجازهٔ صاحب گوشی و فعال بودن ADB و اتصال شبکه روی گوشی، از ریشهٔ پروژه اجرا کنید.

    python tools/usb_activation.py --serial SERIAL --seconds 120

ابزار نصب یا حذف انجام نمی‌دهد. پروکسی سیستم موقتاً فقط اتصال HTTPS به API مستقیم مترومکس را از USB عبور می‌دهد. اینترنت برنامه‌های دیگر ممکن است موقتاً قطع شود. ابزار روی گوشی دارای تنظیم پروکسی قبلی اجرا نمی‌شود. کابل و برنامه را تا پیام بازگردانی متصل نگه دارید. اگر فرایند به‌اجبار بسته شد و پروکسی محلی ابزار باقی ماند، پس از اتصال مجدد با `adb -s SERIAL shell settings put global http_proxy :0` پروکسی را خاموش کنید.
### انتشار تغییر بررسی‌شدهٔ یک آنتن

در ریشه پروژه، پس از پشتیبان تازه با catalog_archive و با Python دارای pgserver، psycopg و cryptography اجرا کنید.
نمونهٔ ساختار ورودی در tools/publish/mahdiyeh.json است. key مشخصات اپراتور، شبکه و CI است.
before تمام ردیف‌های فعلی به ترتیب شناسه ایستگاه و evidence تمام ردیف‌های مطلوب شامل شناسه ایستگاه، تعداد نمونه، خط و جهت است.
جهت نامعلوم null است. حذف یک ردیف از evidence به معنای حذف صریح آن در همین آنتن است.
این ابزار فقط برای نمونه‌های هم‌وزن است. نسخه باید از نسخهٔ فعلی شبکه بالاتر باشد.

    py -3.12 tools/publish/cell_release.py ARCHIVE PLAN NEW_OUTPUT --bin PG_BIN

اجرای پیش‌فرض آرشیو را محلی بازیابی، تغییر و حذف را آزمایش و بسته را با کلید محلی امضا می‌کند.
خروجی باید پوشه‌ای تازه، خصوصی و خارج از Git باشد. فقط پس از تأیید انتشار همان تغییر، با مسیرهای مطلق و هش review اجرا کنید.

    py -3.12 tools/publish/with_password.py cell_release.py ARCHIVE PLAN OUTPUT --bin PG_BIN --apply-reviewed DIGEST

تراکنش نسخهٔ شبکه، دادهٔ عملیاتی، تاریخچه، اسنپ‌شات، بسته و ۱۶ مکمل را با هم ثبت می‌کند. ویرایش دستی جدول یا base_setting جایگزین انتشار نیست.
برای بازگردانی، یک نسخهٔ بالاتر با دادهٔ اصلاحی منتشر کنید. تغییر ساختار به نسخهٔ سازگار Room و حداقل ساخت متناسب با آن نیاز دارد و این ابزار تغییر ساختار را رد می‌کند.
پس از همگام‌سازی و شروع فرایند جدید، نسخه و هش جدول خوانده‌شده در adb -s SERIAL logcat -d -s ReferenceRead:I با خروجی cells مقایسه می‌شود.
