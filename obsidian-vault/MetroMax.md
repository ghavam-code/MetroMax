# مترومکس | راهنمای توسعه و بازبینی

**مبنای کد** · 2026-12-17 · شاخهٔ `work` · [`36c1ecd`](https://github.com/ghavam-code/MetroMax/commit/36c1ecd7b91592c919a75be7cbfa64f820cd4467) · `finish_debug_system_2` · نسخهٔ `1.1.148` با کد `154`

مترومکس دو پرسش را جدا پاسخ می‌دهد. «از کدام راه بروم؟» را برنامه‌ریز با شبکه، زمان و ترجیح سفر پاسخ می‌دهد. «الان کجا هستم؟» را سرویس ردیابی از مشاهدات گوشی برآورد می‌کند. مسیر انتخابی پیش‌بینی را محدود می‌کند ولی شاهد رسیدن نیست. برای مثال، در ۳۰۰ متری ایستگاه اتوبوس امتیاز نزدیکی می‌تواند کامل باشد و ایستگاه فعلی همچنان قبلی بماند.

این فایل را می‌توانید به‌تنهایی در Vault بخوانید. برای منابع بیرون Vault، متن لینک مسیر قابل کپی از ریشهٔ مخزن است. اگر Obsidian آن را باز نکرد، مسیر را در ویرایشگر مخزن باز کنید. «در کد فعلی» یعنی تعریف در این نسخه دیده شده است. «تأییدشده با تست» به اجرای مشخص بخش شواهد برمی‌گردد. وضعیت محیط عملیاتی بدون شاهد مستقل نامشخص است.

## فهرست مطالب

[[#شروع سریع]] · [[#نقشه مخزن]] · [[#مسیر کاربر]] · [[#تشخیص سفر]] · [[#ضبط و پردازش]] · [[#پایگاه داده و صف]] · [[#ساخت و آزمون]] · [[#وب و توزیع]] · [[#معماری ماژولار]] · [[#تصمیم‌ها و شواهد]] · [[#نگهداری]]

## شروع سریع

۱. ابتدا [`AGENTS.md`](../AGENTS.md) را برای روش کار و [`CLAUDE.md`](../CLAUDE.md) را برای قواعد محصول کامل بخوانید. سپس [`docs/DOCUMENTATION_INDEX.md`](../docs/DOCUMENTATION_INDEX.md) را برای نوع سند و تاریخ ببینید. متن یک پیشنهاد یا یک گزارش قدیمی مجوز اجرا نیست.

۲. وضعیت محلی را قبل از تغییر ثبت کنید. اگر درخت کاری از ابتدا تغییر دارد، آن را در گزارش تفکیک و حفظ کنید. برای فهم یک ادعا، از مسیر UI تا تصمیم Kotlin، تست، سپس ذخیره یا RPC پیش بروید.

```powershell
git status --short --branch
git log -1 --format="%H %as %s"
git diff --stat
```

۳. برای پیاده‌سازی تازه ابتدا دامنه، فایل‌ها، اثر بر داده، ریسک و آزمون را بنویسید و با `WAITING FOR APPROVAL` منتظر بمانید. بررسی خواندنی و عملیات عادی صریح طبق AGENTS مجازند. `APPROVED` در همان دامنه شامل رفع اشکال برگشت‌پذیر و ادامه پس از وقفه است. تغییر اساسی دامنه یا اقدام برگشت‌ناپذیر به مجوز مستقل نیاز دارد. مجوز ساخت، اجازهٔ نصب، کامیت، Push یا تغییر سرور نیست.

۴. از `data/` ریشه، `database-connection.txt`، هویت و ضبط خصوصی، تنظیمات محلی محرمانه و کلیدها دور بمانید. Debug را متصل به سرویس واقعی فرض کنید. برای بررسی از دادهٔ ساختگی آزمون موجود، سرور موقت یا نمونهٔ مجاز جداشده استفاده کنید. پیامک، شاهکار، ثبت سفر و امتیاز واقعی را برای تست نفرستید. APK مدیر خصوصی است.

۵. تغییر را با `git diff --check`، `git status --short`، بررسی فایل‌های تازه، سازگاری Room و هر دو گونه بازبینی کنید. علت شکست را پیدا کنید و با اصلاح مشخص دوباره بسنجید. پس از سه تکرار همان علت، کارهای مستقل را ادامه دهید و مانع را گزارش کنید. گزارش فارسی باید محیط، کامیت، آزمون اجراشده و نشده، ریسک، و نتیجهٔ واقعی را جدا کند.

### کجا دنبال چه چیزی بگردم

|موضوع|سند مرجع|نقطهٔ شروع کد|وضعیت|
|---|---|---|---|
|قاعدهٔ کار|[`AGENTS.md`](../AGENTS.md)|[`CLAUDE.md`](../CLAUDE.md)|لازم‌الاجرا|
|گونه و ساخت|[`docs/DEVELOPMENT_SETUP.md`](../docs/DEVELOPMENT_SETUP.md)|[`android/app/build.gradle.kts`](../android/app/build.gradle.kts)|در کد فعلی|
|شروع و مرجع|[`docs/INSTALLATION_AUDIT_FA.md`](../docs/INSTALLATION_AUDIT_FA.md)|[`android/app/src/main/java/ir/metromax/ui/AppShell.kt`](../android/app/src/main/java/ir/metromax/ui/AppShell.kt)|ممیزی تاریخی، کد جاری مقدم است|
|حساب|[`docs/LOGIN_V3.md`](../docs/LOGIN_V3.md)|[`android/app/src/main/java/ir/metromax/online/PassengerLogin.kt`](../android/app/src/main/java/ir/metromax/online/PassengerLogin.kt)|تحویل پیامک نامشخص|
|دسترسی|[`docs/DATABASE_DESIGN.md`](../docs/DATABASE_DESIGN.md)|[`android/app/src/main/java/ir/metromax/profile/AccessPolicy.kt`](../android/app/src/main/java/ir/metromax/profile/AccessPolicy.kt)|پیش‌فرض قابل تغییر با سیاست سرور|
|سفر و هشدار|[[#تشخیص سفر]]|[`android/app/src/main/java/ir/metromax/tracking/TrackingService.kt`](../android/app/src/main/java/ir/metromax/tracking/TrackingService.kt)|نیازمند آزمون میدانی|
|معماری ماژولار|[`docs/ARCHITECTURE_MODULARITY.md`](../docs/ARCHITECTURE_MODULARITY.md)|[`android/app/src/test/java/ir/metromax/ArchitectureBoundaryTest.kt`](../android/app/src/test/java/ir/metromax/ArchitectureBoundaryTest.kt)|مرز Domain و Android|
|زبان رابط|[`docs/ANDROID_LOCALIZATION.md`](../docs/ANDROID_LOCALIZATION.md)|[`android/app/src/main/java/ir/metromax/data/settings/AppLocale.kt`](../android/app/src/main/java/ir/metromax/data/settings/AppLocale.kt)|زبان سیستم برای پیش‌انتخاب، مهاجرت یک‌باره، صفحهٔ زبان دوزبانه|
|ضبط و آموزش|[[#ضبط و پردازش]]|[`tools/metro_tools/intake.py`](../tools/metro_tools/intake.py)|آزمون محدود محلی|
|قرارداد صف|[`docs/REVIEW_legacy_queue.md`](../docs/REVIEW_legacy_queue.md)|[`tools/publish/sync_v2_migration.sql`](../tools/publish/sync_v2_migration.sql)|نیازمند تأیید استقرار|
|تاریخچهٔ نتایج|[`docs/REVIEW_13_FIXES.md`](../docs/REVIEW_13_FIXES.md)|[`tools/publish/test_sync_isolated.py`](../tools/publish/test_sync_isolated.py)|اجرای قبلی روی محیط ایزوله|
|وب|[`website/README.md`](../website/README.md)|[`website/scripts/build.py`](../website/scripts/build.py)|ساخت محلی انجام شده؛ انتشار روی آروان در این نوبت انجام نشد|

## نقشه مخزن

`android/app` یک ماژول Android با Kotlin و Jetpack Compose است. در [`android/app/build.gradle.kts`](../android/app/build.gradle.kts) محور `edition` با دو مقدار `user` و `admin` مستقل از `debug` و `release` است. کد مشترک در `android/app/src/main/`، تفاوت‌ها در `android/app/src/user/` و `android/app/src/admin/` و آزمون‌ها در `android/app/src/test/`، `android/app/src/testAdmin/` و `android/app/src/androidTest/` هستند. صرف مخفی‌بودن یک دکمه مرز امنیتی نیست. پرچم `ADMIN_EDITION`، کد مختص گونه و مجوز سرور را با هم بررسی کنید.

```mermaid
flowchart TD
  UI["Compose و ViewModel"] --> Plan["برنامه‌ریز و شبکه محلی"]
  UI --> Service["TrackingService"]
  Plan --> Service
  Sensors["سلول و GPS"] --> Service
  Service --> Events["رویداد سفر و اعلان"]
  Service --> Hist["تاریخچه و Outbox"]
  Service --> Journal["ضبط خام Admin"]
  Hist --> Sync["SyncWorker"]
  Sync --> Server["Supabase و RPC"]
  Journal --> Upload["UploadWorker"]
  Upload --> Server
  Server --> Ref["کنترل امضا و فعال‌سازی مرجع"]
  Ref --> Plan
  Journal --> Tools["ابزار Python با ورودی مجاز"]
  Tools --> Bundle["تولید مرجع و انتشار مجاز"]
  Bundle --> Server
  APK["User Release امضاشده"] --> Web["سایت ایستا و آروان"]
```

[`android/app/src/main/java/ir/metromax/AppContainer.kt`](../android/app/src/main/java/ir/metromax/AppContainer.kt) وابستگی‌ها را می‌سازد. [`android/app/src/main/java/ir/metromax/ui/MainViewModel.kt`](../android/app/src/main/java/ir/metromax/ui/MainViewModel.kt) وضعیت برنامه را به UI می‌رساند. سرویس پیش‌زمینه تصمیم سفر را بیرون از عمر صفحه نگه می‌دارد. کار شبکه و فایل را روی رشتهٔ اصلی اجرا نکنید. اگر نمایش با هشدار فرق دارد، ابتدا خروجی موتور و رویداد را مقایسه کنید، سپس جمع‌آوری وضعیت در Compose و کانال اعلان را بررسی کنید. گراف محلی `graphify-out/graph.json` و `graphify-out/GRAPH_REPORT.md` برای یافتن ارتباطات مفید است. مسیر فراخوانی را در کد تأیید کنید.

## مسیر کاربر

### از نصب تا شروع آفلاین

- **در کد فعلی** · در `AppShell`، کاربر تازه صفحهٔ معرفی و انتخاب شهر را می‌بیند. ارتقای دارای مجوزهای ضروری می‌تواند معرفی را رد کند. وقتی مرجع آماده نیست، `ReferenceActivation` به `activateReference` متصل می‌شود. در شکست، ابتدا فعال‌سازی مرجع و وضعیت شبکه را بررسی کنید. صفحهٔ خالی هنگام خواندن اولیهٔ تنظیمات به‌تنهایی نشانهٔ خرابی پایگاه نیست.
- در [`android/app/src/main/java/ir/metromax/data/reference/ReferenceDatabase.kt`](../android/app/src/main/java/ir/metromax/data/reference/ReferenceDatabase.kt)، `available` و `open` برای Debug از `database/debug-reference.db` استفاده می‌کنند. در Release، مرجع فعال قبلی شروع آفلاین را ممکن می‌کند. نصب تازهٔ فاقد فایل باید بسته را بگیرد. [`android/app/src/main/java/ir/metromax/online/ReferenceUpdates.kt`](../android/app/src/main/java/ir/metromax/online/ReferenceUpdates.kt) در `check` و `verifiedBundle` نسخه، حداقل نسخهٔ برنامه، امضا و checksum را بررسی می‌کند. `verified_reference` در [`tools/publish/schema_v2.sql`](../tools/publish/schema_v2.sql) مهمان فعال را هم می‌پذیرد. نام تابع به‌تنهایی الزام احراز هویت کامل را نمی‌رساند. [`android/app/src/main/java/ir/metromax/data/reference/ReferenceImport.kt`](../android/app/src/main/java/ir/metromax/data/reference/ReferenceImport.kt) پایگاه آماده را فعال می‌کند. خرابی دانلود نباید مرجع سالم قبلی را جایگزین کند.
- **Free** · در پیش‌فرض `Feature`، برنامه‌ریزی `TRIP`، راهنما و پروفایل آزادند. `LIVE`، `TRIP_TRACKING` و `LIVE_TRAINS` به Pro وابسته‌اند. رتبه‌بندی واقعی و کیف پول شرط هویت دارند. دسترسی واقعی را با `AccessPolicy.need` و `allows` و تنظیمات دریافت‌شده بررسی کنید. آزاد بودن مسیریابی به معنی آزاد بودن ردیابی نیست.

### حساب، دسترسی و خرید

|گام|پیاده‌سازی و حالت شکست|روش بررسی|
|---|---|---|
|مهمان و ورود|[`android/app/src/main/java/ir/metromax/online/AppAccount.kt`](../android/app/src/main/java/ir/metromax/online/AppAccount.kt) ثبت مهمان و نگهداری اعتبار را مدیریت می‌کند. `PassengerLogin.exchange` برای ارسال و تأیید از `login_flow`، برای رمز از `login_password`، برای تغییر از `login_change` و برای سایر عملیات از `login_manage` استفاده می‌کند.|حالت مهمان، حساب تأییدشده و نشست پایان‌یافته را جدا بررسی کنید.|
|بازیابی و تغییر گوشی|طبق LOGIN_V3، ورود موفق روی گوشی دیگر نشست قبلی را باطل می‌کند. برای فراموشی رمز، ورود پیامکی با همان هویت و تعیین رمز در پنجرهٔ ده دقیقه‌ای پیش‌بینی شده است. تغییر شماره نیازمند تأیید جدید و تطبیق است. قطعی شبکه معادل ابطال قطعی نیست.|در محیط آزمایش `CHECK`، بازگشت شبکه و پاسخ دیررس نشست قبلی را با [`tools/publish/login_v3.sql`](../tools/publish/login_v3.sql) تطبیق دهید.|
|OTP و شاهکار|[`docs/LOGIN_V4.md`](../docs/LOGIN_V4.md) قرارداد جاری است. سهمیهٔ تعدادی در [`tools/publish/otp_daily.sql`](../tools/publish/otp_daily.sql) است و بودجهٔ ریالی داخلی ندارد. اعتبار مالی را مالک از پنل ارائه‌دهنده می‌بیند. مصرف واقعی در `provider_daily_spend` و کوئری‌های همان سند دیده می‌شود. توقف اضطراری `halted` است.|وضعیت استقرار سرور از روی مخزن به‌تنهایی معلوم نیست. پیامک و شاهکار واقعی را برای آزمون نفرستید. آزمون هم‌زمانی روی PostgreSQL موقت است، نه پایگاه زنده.|
|اشتراک|[`android/app/src/main/java/ir/metromax/online/BaseSettings.kt`](../android/app/src/main/java/ir/metromax/online/BaseSettings.kt) در `proForAll` کلید `Skipping_pro_and_enable_pro_for_all` و مقدار جایگزین `pro_for_all` را می‌خواند. [`android/app/src/main/java/ir/metromax/profile/ProfileRepository.kt`](../android/app/src/main/java/ir/metromax/profile/ProfileRepository.kt) آن را به `openAccess` وصل می‌کند. `realAccess` این وضعیت را با اشتراک مؤثر ترکیب می‌کند.|ترویج عمومی خرید ثبت نمی‌کند و شرط هویت را حذف نمی‌کند. [`android/app/src/test/java/ir/metromax/profile/OpenAccessTest.kt`](../android/app/src/test/java/ir/metromax/profile/OpenAccessTest.kt) و تاریخ امضاشدهٔ `app_entitlement` را بررسی کنید. مقدار زندهٔ کلید نامشخص است.|
|خرید|[`android/app/src/main/java/ir/metromax/ui/profile/ProfileViewModel.kt`](../android/app/src/main/java/ir/metromax/ui/profile/ProfileViewModel.kt) در `buyPro` ابتدا تأیید حساب را می‌سنجد و فقط پس از `AccountResult.Ok` اعتبار را تمدید می‌کند. [`android/app/src/main/java/ir/metromax/profile/HttpAccountService.kt`](../android/app/src/main/java/ir/metromax/profile/HttpAccountService.kt) در `buy` فعلاً `NeedsServer` برمی‌گرداند.|نمایش طرح و قیمت شاهد پرداخت موفق نیست. تکمیل و آزمون پرداخت باز است.|

**اختلاف منبع** · توضیح هدیهٔ قدیمی در CLAUDE با `grant_welcome` در schema_v2 یکسان نیست. تابع در این نسخه حساب فعال با سطح تأیید حداقل ۱ و هویت مشخص را می‌سنجد و هدیهٔ ۳۰ روزه را با کنترل تکرار هویت و حساب ثبت می‌کند. مقدار روی سرور و فعال‌بودن هدیه برای کاربر مشخص از روی فایل قابل تعیین نیست.

در SQL، `is_pro` و `pro_for_all_tick` به همان کلید سراسری وابسته‌اند. دسترسی عمومی و تمدید اشتراک‌های جاری را از خرید و کنترل `is_paid_pro` جدا بررسی کنید. وجود تابع زمان‌بندی را اثبات نمی‌کند. برای اختلاف هدیه، بخش ۳ [`docs/DATABASE_DESIGN.md`](../docs/DATABASE_DESIGN.md) ثبت یک‌باره بر اساس هویت را شرح می‌دهد.

### نقشه و مدیریت

[`android/app/src/main/java/ir/metromax/ui/live/LiveScreen.kt`](../android/app/src/main/java/ir/metromax/ui/live/LiveScreen.kt) و [`android/app/src/main/java/ir/metromax/ui/live/LiveMap.kt`](../android/app/src/main/java/ir/metromax/ui/live/LiveMap.kt) را از وضعیت سفر دنبال کنید. نام انگلیسی برچسب نقشه از `data/seed/map_place_english.csv` در همان فایل فشرده است؛ جست‌وجوی ایستگاه نام مستعار `station_search_aliases.csv` را هم می‌بیند. پوشش: `python tools/check_map_english.py`. برای عیب‌یابی، انتخاب شهر، دسترسی زنده، وجود مرجع، ایستگاه فعلی و ایستگاه بعدی را به همین ترتیب بسنجید. برنامهٔ حرکت و نمایش قطار را از مکان اندازه‌گیری‌شدهٔ گوشی جدا کنید. در نسخهٔ مدیر، پیمایش، ثبت و بررسی آنلاین مسیرهای جدا دارند. [`android/app/src/admin/java/ir/metromax/online/AdminOnlineClient.kt`](../android/app/src/admin/java/ir/metromax/online/AdminOnlineClient.kt) با نشست مدیر کار می‌کند. خطای مجوز را با حساب مسافر یا با گسترش دسترسی جبران نکنید.

## تشخیص سفر

### انتخاب مسیر و تغییر وسیله

[`android/app/src/main/java/ir/metromax/planner/TripPlanner.kt`](../android/app/src/main/java/ir/metromax/planner/TripPlanner.kt) مسیر را از مبدأ، مقصد و زمان می‌سازد. در [`android/app/src/main/java/ir/metromax/planner/RouteAlternatives.kt`](../android/app/src/main/java/ir/metromax/planner/RouteAlternatives.kt)، `preferred` گزینهٔ سریع و گزینهٔ مترو را به `RoutePreference.choose` می‌دهد. نقطهٔ GPS خودکار الزاماً ایستگاه اتوبوس انتخاب‌شده نیست. انتخاب دستی ایستگاه BRT بر ترجیح اثر دارد. `only` برای محدود کردن وسیله است. در حالت آفلاین [`android/app/src/main/java/ir/metromax/planner/OfflineRoute.kt`](../android/app/src/main/java/ir/metromax/planner/OfflineRoute.kt) و شهر انتخابی را بررسی کنید. نبود مسیر معتبر را با ساختن مختصات رفع نکنید.

[`android/app/src/main/java/ir/metromax/engine/WayLegs.kt`](../android/app/src/main/java/ir/metromax/engine/WayLegs.kt) سفر ترکیبی را به بخش‌ها تقسیم می‌کند. در [`android/app/src/main/java/ir/metromax/engine/TripTracker.kt`](../android/app/src/main/java/ir/metromax/engine/TripTracker.kt)، `progress` توقف‌های واقعی، ایستگاه بعد و تعویض را از بخش باقی‌ماندهٔ مسیر به دست می‌آورد. `onArrived` پیش‌آلارم، مقصد و خروج از مسیر را از هم جدا می‌کند. در مسیر دارای ایستگاه تکراری موقعیت فعلی در توالی هم مهم است. [`android/app/src/main/java/ir/metromax/tracking/AutomaticRerouting.kt`](../android/app/src/main/java/ir/metromax/tracking/AutomaticRerouting.kt) مسیر اصلاحی را از ایستگاه تشخیص‌داده‌شده می‌سازد. برای تشخیص تغییر وسیله [`android/app/src/main/java/ir/metromax/engine/detection/TransitModeDetector.kt`](../android/app/src/main/java/ir/metromax/engine/detection/TransitModeDetector.kt) و [`android/app/src/main/java/ir/metromax/engine/detection/ModeTransitionPolicy.kt`](../android/app/src/main/java/ir/metromax/engine/detection/ModeTransitionPolicy.kt) را با انتخاب نهایی سرویس مقایسه کنید. شاهد مستقل تغییر حالت می‌تواند مسیر را اصلاح کند. یک نقطهٔ نزدیک خط مجاور دلیل کافی نیست.

### از اسکن تا رسیدن

در سرویس، دادهٔ خام و نمونهٔ قابل استفاده را تفکیک کنید. `GpsPolicy.read` و `afterScan` در [`android/app/src/main/java/ir/metromax/tracking/GpsPolicy.kt`](../android/app/src/main/java/ir/metromax/tracking/GpsPolicy.kt) نیاز به گیرنده را با وضعیت سفر، نزدیکی به سطح، BRT، ضبط و اختلال تماس تطبیق می‌دهند. در [`android/app/src/main/java/ir/metromax/engine/TrackingEngine.kt`](../android/app/src/main/java/ir/metromax/engine/TrackingEngine.kt)، `onScan` شواهد سلولی و سطحی را به تخمین و رویداد تبدیل می‌کند. حین سفر BRT، `BrtTracker.onFix` مسیر فعال را دنبال می‌کند. اگر هشدار نمایش داده نشد، ابتدا ایستگاه بعد، سن نمونه و رویداد `nearStop` و سپس تنظیمات UI و کانال اعلان را بررسی کنید.

|حالت|رفتار و پیش‌فرض کد|عامل خطا و روش بررسی|
|---|---|---|
|متروی زیرزمینی|`CellKnowledge`، `SignalMotion` و `BeliefTracker` در موتور، شواهد سلول سرویس‌دهنده و همسایه، حرکت و پیوستگی مسیر را ترکیب می‌کنند. در [`android/app/src/main/java/ir/metromax/engine/EngineConfig.kt`](../android/app/src/main/java/ir/metromax/engine/EngineConfig.kt) وزن پایهٔ سرویس‌دهنده ۳ و همسایه ۰٫۸ است. حد عادی ۰٫۶ با دو اسکن و شروع اولیه ۰٫۸۵ با سه اسکن و پیش‌فرض دو شاهد است.|این اعداد بخشی از تصمیم‌اند. استثناهای تک‌سیم، توقف و گسست را در `TrackingEngine` بررسی کنید. آنتن مشترک، تونل یا نبود داده می‌تواند نتیجه را عقب بیندازد. برای سکوی زیرزمینی GPS مصنوعی در نظر نگیرید.|
|متروی روزمینی|[`android/app/src/main/java/ir/metromax/engine/SurfaceGps.kt`](../android/app/src/main/java/ir/metromax/engine/SurfaceGps.kt) فقط سکوی سطحی خط مربوط را می‌سنجد. شعاع مدل سکو ۱۵۰ متر به‌علاوهٔ خطای نمونه، برد معمول ۵۰۰ متر و سهم GPS از ۰٫۶ نزدیک سکو تا ۰٫۴ در مرز است. شواهد سکوی مشترک تقسیم می‌شود.|این سهم احتمال نهایی رسیدن نیست. `SurfaceWatch.check` نزدیک‌شدن به ایستگاه بعد را مستقل در ۴۰۰ متر می‌سنجد. [`android/app/src/test/java/ir/metromax/engine/SurfaceGpsTest.kt`](../android/app/src/test/java/ir/metromax/engine/SurfaceGpsTest.kt) و شاهد توقف را بررسی کنید.|
|BRT|[`android/app/src/main/java/ir/metromax/engine/BrtTracker.kt`](../android/app/src/main/java/ir/metromax/engine/BrtTracker.kt) مقصد بعدی مسیر را مقدم می‌داند. پس از خروج از محدودهٔ ۶۰ متر به‌علاوهٔ خطا، حرکت سازگار و فاصلهٔ باقی‌ماندهٔ حداکثر ۴۰۰ متر می‌تواند هشدار بسازد. امتیاز در ۴۰۰ متر ۰٫۸ و در ۳۰۰ متر ۱ است.|رسیدن معمول به GPS معتبر، پیشروی و فاصلهٔ حداکثر ۵۰ متر یا شواهد توقف نزدیک سکو نیاز دارد. عبور معتبر و بازیابی قواعد جدا دارند. انتخاب مسیر و دور بودن ایستگاه‌های دیگر ضعف GPS را جبران نمی‌کند.|

**کیفیت نمونه در کد فعلی** · [`android/app/src/main/java/ir/metromax/engine/detection/GpsQuality.kt`](../android/app/src/main/java/ir/metromax/engine/detection/GpsQuality.kt) و [`android/app/src/main/java/ir/metromax/engine/detection/DetectionConfig.kt`](../android/app/src/main/java/ir/metromax/engine/detection/DetectionConfig.kt) مختصات، دقت مثبت و متناهی، سرعت معتبر تا ۵۵ متر بر ثانیه و زمان را کنترل می‌کنند. سن قابل استفاده برای تصمیم‌های این بخش حداکثر ۱۰ ثانیه است. خطا تا ۱۰۰ متر برای نزدیک‌شدن اتوبوس، تا ۵۰ متر برای رسیدن عادی و هشدار سطحی و تا ۳۰ متر برای بازیابی قابل قبول است. دقت گزارش‌شده تضمین مکان واقعی نیست.

- [`android/app/src/main/java/ir/metromax/engine/GpsJamFilter.kt`](../android/app/src/main/java/ir/metromax/engine/GpsJamFilter.kt) جهش ناممکن را با لحاظ خطای دو نمونه یا سرعت گزارش‌شده بالای ۲۰۰ کیلومتر بر ساعت رد می‌کند. خروج از اختلال به سه نمونهٔ متوالی باورپذیر نیاز دارد. نمونهٔ تکراری تأیید مستقل نیست.
- [`android/app/src/main/java/ir/metromax/tracking/PositionWarning.kt`](../android/app/src/main/java/ir/metromax/tracking/PositionWarning.kt) در اتوبوس نبود سلول را جایگزین مشکل GPS نمی‌کند. پس از ۱۲ ثانیه ضعف، بنر بی‌صدا ظاهر و پس از ۳ ثانیه بهبود رفع می‌شود. مجوز و خاموش بودن مکان را جدا بررسی کنید. در تونل فقدان سلول را با اختلال GPS اتوبوس یکی نگیرید.
- در [`android/app/src/main/java/ir/metromax/engine/RouteApproach.kt`](../android/app/src/main/java/ir/metromax/engine/RouteApproach.kt)، `remaining` از هندسهٔ جهت‌دار استفاده می‌کند. نبود هندسه محاسبه را به فاصلهٔ مستقیم محدود می‌کند. `PlatformApproach.reached` محدودهٔ ۸۵ متر، خطای حداکثر ۴۰ متر و تاریخچهٔ نزدیک‌شدن، کاهش سرعت یا توقف را بررسی می‌کند. رسیدن با هر نمونه در این شعاع قطعی نیست.
- در [`android/app/src/main/java/ir/metromax/engine/BusProgress.kt`](../android/app/src/main/java/ir/metromax/engine/BusProgress.kt) عبور سریع با دو نمونهٔ دقیق در دو سوی سکو، شعاع ۱۲۰ متر، خطای جانبی حداکثر ۲۰ متر و هشدار قبلی ارزیابی می‌شود. برای بازیابی پس از وقفهٔ حداقل ۲۰ ثانیه، پنجرهٔ ۳۰ ثانیه‌ای و حداکثر سه توقف پیش رو مطرح‌اند. نامزد بعدی باید در ۱۵۰ متر باشد. دو نمونه با فاصلهٔ زمانی حداکثر ۱۵ ثانیه، پیشروی حداقل ۱۲ متر و حداقل به اندازهٔ خطای نمونه، سرعت ۲٫۵ تا ۴۰ متر بر ثانیه و نهایتاً فاصلهٔ حداکثر ۵۰ متر لازم‌اند. برای ایستگاه‌های از دست رفته اعلان ساختگی صادر نمی‌شود.

### استثنای تماس و تغییر حالت

در `TrackingService.callFallbackOn` فقط هنگام سفر مترو، بدون بخش فعال اتوبوس و با `calls.disrupted`، روش جایگزین فعال می‌شود. در [`android/app/src/main/java/ir/metromax/engine/CallGpsFallback.kt`](../android/app/src/main/java/ir/metromax/engine/CallGpsFallback.kt)، `stationFor` نزدیک‌ترین توقفِ پیش رو با مختصات معلوم را تا ۴۰۰ متر، سن حداکثر ۱۰ ثانیه و خطای حداکثر ۱۵۰ متر انتخاب می‌کند. این قاعده حتی برای زیرزمین می‌تواند از طریق `confirmByGps` رسیدن بسازد و با هشدار عادی ۴۰۰ متر فرق دارد. هر ایستگاه در این دوره یک بار اعلام می‌شود. با پایان اختلال فهرست پاک می‌شود. [`android/app/src/test/java/ir/metromax/engine/CallGpsFallbackTest.kt`](../android/app/src/test/java/ir/metromax/engine/CallGpsFallbackTest.kt) را برای بررسی حدود انتخاب بخوانید.

در `ModeTransitionPolicy.accepts` تأیید نامزد یکسان با امتیاز ۱۰۰ حداقل ۶ ثانیه، از ۸۰ تا زیر ۱۰۰ حداقل ۹ ثانیه و برای امتیاز پایین‌تر ۱۵ ثانیه زمان می‌خواهد. طولانی‌ترین زمان لازم در دنباله ملاک است. تغییر نامزد، زمان پس‌رونده یا فاصلهٔ بیشتر از ۱۰ ثانیه شمارش را از نو شروع می‌کند. این مرحله از تشخیص حالت، جای اعلام رسیدن در موتور فعال را نمی‌گیرد.

### اعلان و محدودیت اجرا

[`android/app/src/main/java/ir/metromax/tracking/SurfaceWatch.kt`](../android/app/src/main/java/ir/metromax/tracking/SurfaceWatch.kt) و `BrtTracker` اولین نمونهٔ معتبر داخل شعاع را پس از خروج از مبدأ هم می‌پذیرند. نوسان اطراف مرز نباید اعلان را تکثیر کند. اگر رسیدن از قبل تأیید شده است هشدار فاصله نباید جای آن را بگیرد. [`android/app/src/main/java/ir/metromax/notify/ArrivalAlerts.kt`](../android/app/src/main/java/ir/metromax/notify/ArrivalAlerts.kt) برای ایستگاه معمولی تنظیمات اعلان ایستگاه و برای پیاده‌شدن تنظیمات صدای آلارم، شدت و لرزش را به کار می‌برد. سرویس هم‌زمانی `PreAlarm` را بررسی می‌کند. [`android/app/src/main/java/ir/metromax/tracking/RideEvents.kt`](../android/app/src/main/java/ir/metromax/tracking/RideEvents.kt) پایان بخش میانی را تعویض می‌داند و مقصد نهایی را جدا پردازش می‌کند. سناریوهای [`docs/proposals/alarm-scenarios.md`](../docs/proposals/alarm-scenarios.md) را با [`android/app/src/test/java/ir/metromax/tracking/AlarmScenarioTest.kt`](../android/app/src/test/java/ir/metromax/tracking/AlarmScenarioTest.kt) تطبیق دهید.

[`android/app/src/main/AndroidManifest.xml`](../android/app/src/main/AndroidManifest.xml) مجوزهای سرویس پیش‌زمینه و مکان را اعلام می‌کند. سفر را از UI شروع کنید. هنگام عوض‌کردن تب، خاموشی صفحه، تماس یا محدودیت باتری، دریافت اسکن و اجرای سرویس را مستقل از اتصال شبکه بسنجید. ماندن وضعیت در سرویس تضمین بازیابی پس از کشته‌شدن فرایند نیست. روی گوشی مجاز ترتیب هشدار، رسیدن، ایستگاه بعد و توقف‌های باقی‌مانده را ثبت کنید. آزمون بدون اینترنت را پس از آماده‌سازی مرجع انجام دهید.

### دو نمونه برای بازبینی

- **ورزشگاه آزادی** · [`android/app/src/test/java/ir/metromax/engine/PlatformApproachTest.kt`](../android/app/src/test/java/ir/metromax/engine/PlatformApproachTest.kt) در `azadiDistancesSurviveTheGapWithoutCountingCachedFixes` فاصله‌های ۵۵، ۳۶، ۳۰ و سپس ۴۵ متر را بررسی می‌کند. تکرار نمونه در ثانیهٔ ۱۸ رسیدن ایجاد نمی‌کند و در ثانیهٔ ۹۸ شواهد پذیرفته می‌شوند. این آزمون فاصله و وقفه است. تأیید میدانی امروز یا اثبات عملکرد برای هر نوع کاهش سرعت نیست.
- **توحید و مدافعان سلامت** · [`android/app/src/test/java/ir/metromax/engine/MixedRouteAuditTest.kt`](../android/app/src/test/java/ir/metromax/engine/MixedRouteAuditTest.kt) در `towhidStreetAndModafeanPlatformPreferMetroToAzadegan` مسیر ترجیحی به آزادگان، انتخاب دستی و اصلاح مسیر با حفظ مقصد و پیش‌آلارم را روی مرجع آزمون می‌سنجد. نتیجهٔ برنامه‌ریز را به دقت GPS خیابان تعمیم ندهید. [`android/app/src/test/java/ir/metromax/engine/BusProgressTest.kt`](../android/app/src/test/java/ir/metromax/engine/BusProgressTest.kt) ورود با خطای ۸۰ متر، عبور از مرز ۴۰۰، تکرار ایستگاه و بازیابی را جدا پوشش می‌دهد.

## ضبط و پردازش

|مرحله|مرجع و خروجی|کنترل و محدودیت|
|---|---|---|
|۱. مشاهده|[`android/app/src/main/java/ir/metromax/tracking/RideLog.kt`](../android/app/src/main/java/ir/metromax/tracking/RideLog.kt) در `openIfNeeded` نشست خام را برای Admin در پیمایش یا با `recordTrips` باز می‌کند. [`android/app/src/main/java/ir/metromax/tracking/ScanJournal.kt`](../android/app/src/main/java/ir/metromax/tracking/ScanJournal.kt) اسکن و تخمین را ثبت می‌کند. `RideRecorder` تاریخچهٔ سفر را جدا نگه می‌دارد.|User نباید امکان آپلود فایل خام مدیر پیدا کند. اسکن بدون سلول شاهد شکاف پوشش است. علامت دستی ایستگاه و زمان را از تخمین خودکار متمایز کنید.|
|۲. خروجی|[`android/app/src/main/java/ir/metromax/data/journal/ExportFormat.kt`](../android/app/src/main/java/ir/metromax/data/journal/ExportFormat.kt) ساختار نشست، اسکن و علامت را تعریف می‌کند. [`android/app/src/main/java/ir/metromax/data/journal/JournalRepository.kt`](../android/app/src/main/java/ir/metromax/data/journal/JournalRepository.kt) حداکثر ۱۰۰ نشست بسته را رزرو می‌کند. [`android/app/src/main/java/ir/metromax/data/journal/RecordingWriter.kt`](../android/app/src/main/java/ir/metromax/data/journal/RecordingWriter.kt) فایل موقت را همگام و با نام یکتا و hard link منتشر می‌کند.|نشست فعال کنار می‌ماند. قطع پس از انتشار با نام رزروشده قابل پیگیری است. کمبود فضا و پشتیبانی فایل‌سیستم روی دستگاه را بسنجید.|
|۳. ارسال|[`android/app/src/main/java/ir/metromax/online/UploadWorker.kt`](../android/app/src/main/java/ir/metromax/online/UploadWorker.kt) با محدودیت Admin فایل‌ها را برای `phone_uploads` می‌فرستد. نام خروجی و رسید تحویل دو مرحله‌اند. `deleteExported` فقط ردیف‌های بستهٔ صادر و تحویل‌شده را هدف می‌گیرد.|فایل ارسالی برای اشتراک‌گذاری می‌ماند. در [`tools/publish/upload_retry_migration.sql`](../tools/publish/upload_retry_migration.sql) تکرار همان فرستنده، نام و محتوا برای قالب جدید مهار و تعارض محتوا رد می‌شود. فعال بودن trigger در تولید نامشخص است.|
|۴. ورود|[`tools/metro_tools/intake_validation.py`](../tools/metro_tools/intake_validation.py) و [`tools/metro_tools/intake.py`](../tools/metro_tools/intake.py) در `import_file` هر دو قالب `metromax.export.v1` و `metroyab.export.v1` را می‌پذیرند. قالب ورودی در `import_batch` حفظ می‌شود.|شناسهٔ نشست باید رشتهٔ معتبر غیرخالی باشد. نوع عددی یا تهی را تبدیل نکنید. به شمارندهٔ خطا، هش تکراری و شمارش واقعی درج علامت توجه کنید.|
|۵. پالایش|`_clean_cell` پس از محدودسازی `CELL_LIMITS` برای GSM، WCDMA، LTE و NR، MCC/MNC و CID یا زوج PCI و کانال را بررسی می‌کند. UMTS به WCDMA نگاشت می‌شود.|مقادیر ناموجود Android و خارج از بازه حذف می‌شوند. صفر معتبر و جایگاه سیم‌کارت حفظ می‌شوند. مشاهدات `raw_only` برای آموزش پذیرفته نمی‌شوند.|
|۶. یادگیری|[`tools/metro_tools/labeling.py`](../tools/metro_tools/labeling.py) در `label_session` اسکن، علامت و شبکه را تلفیق می‌کند. [`tools/metro_tools/promote.py`](../tools/metro_tools/promote.py) در `decide` و `run` شواهد وزن‌دار را برای ارتقا می‌سنجد.|ورود فایل موفق مساوی پذیرش سلول در مرجع نیست. نقش منبع و تعارض ایستگاه‌ها را کنترل کنید. [`tools/tests/test_pipeline.py`](../tools/tests/test_pipeline.py) سناریوهای مصنوعی دارد.|
|۷. ساخت و ارزیابی|[`tools/metro_tools/app_export.py`](../tools/metro_tools/app_export.py) در `build` مرجع اپ را از دادهٔ پذیرفته‌شده می‌سازد. [`tools/publish/publish_reference.py`](../tools/publish/publish_reference.py) مرحلهٔ مجزای انتشار امضاشده است.|نسخهٔ داده با نسخهٔ Room متفاوت است. مقایسهٔ Replay باید با ورودی ثابت و تفکیک دادهٔ آموزش از ارزیابی انجام شود. برای بازبینی مستندات نیازی به ساخت یا انتشار نیست.|

## پایگاه داده و صف

برای وضعیت Supabase در ۱۹ دسامبر ۲۰۲۶، مهاجرت محدود حساب V4، سازگاری نسخه‌ها، عامل پردازش و برنامه بازگشت، [راهنمای استقرار حساب](../docs/ACCOUNT_V4_DEPLOYMENT.md) را بخوانید. V4 و زمان‌بندی عامل فعال شده‌اند و یک بازیابی واقعی و ورود دوباره موفق بوده‌اند.

### ماندگاری محلی

[`android/app/src/main/java/ir/metromax/data/crypto/EncryptedDatabases.kt`](../android/app/src/main/java/ir/metromax/data/crypto/EncryptedDatabases.kt) به کمک SQLCipher و کلید تصادفی ۳۲ بایتی محافظت‌شده با Keystore و `SecretBox` پایگاه‌های متصل به `encrypted` را باز می‌کند. مسیر تبدیل نسخه‌های قدیمی را از مهاجرت جدول‌ها جدا بررسی کنید. حکم رمزگذاری پایگاه به همهٔ JSONها، تنظیمات یا فایل ساخت تعمیم ندارد.

|پایگاه و مرجع|نسخه|مسیر ارتقا و خطای مهم|
|---|---|---|
|`ReferenceDatabase` در بخش شروع|۱۲|Debug از asset محلی و Release از مرجع رمزگذاری‌شدهٔ فعال استفاده می‌کند. جایگزینی پس از اعتبارسنجی انجام می‌شود.|
|[`android/app/src/main/java/ir/metromax/data/history/HistoryDatabase.kt`](../android/app/src/main/java/ir/metromax/data/history/HistoryDatabase.kt)|۳|خودکار ۱ تا ۳. تاریخچهٔ مسافر را با ضبط خام اشتباه نگیرید.|
|[`android/app/src/main/java/ir/metromax/data/journal/JournalDatabase.kt`](../android/app/src/main/java/ir/metromax/data/journal/JournalDatabase.kt)|۵|خودکار ۱ تا ۵. در ۴ به ۵ ستون‌های `exportFile` و `deliveredAt` تهی‌پذیرند. خروجی قدیمی بدون رسید متناظر خودکار حذف نمی‌شود.|
|[`android/app/src/main/java/ir/metromax/data/shops/ShopDaos.kt`](../android/app/src/main/java/ir/metromax/data/shops/ShopDaos.kt)|۸|`ShopDatabase` با زنجیرهٔ خودکار ۱ تا ۸. دادهٔ فروشگاه محلی مدرک پرداخت سرور نیست.|
|[`android/app/src/main/java/ir/metromax/data/outbox/OutboxDatabase.kt`](../android/app/src/main/java/ir/metromax/data/outbox/OutboxDatabase.kt)|۲|مهاجرت دستی ۱ به ۲ ستون‌های `owner`، `due` و `rejectedAt` را اضافه می‌کند. مالک قدیمی نامعلوم می‌ماند.|

برای تغییر طرح، Schema صادرشده در `android/app/schemas/`، مسیر ارتقای نصب قبلی و حفظ ردیف را بررسی کنید. آزمون SQLite حافظه‌ای فقط ساختار را می‌سنجد. آزمون واقعی SQLCipher و ارتقای درجا جداست.

### قرارداد آنلاین

[`docs/DATABASE_DESIGN.md`](../docs/DATABASE_DESIGN.md) مرجع تصمیم داده و [`docs/ONLINE_DATABASE.md`](../docs/ONLINE_DATABASE.md) فرهنگ نام‌های قدیمی است. در `schema_v2.sql`، `base_setting` سیاست و مقادیر قابل تغییر، `app_user` حساب، `subscription` دورهٔ اشتراک، `ride` و `ride_visit` سفر و توقف‌ها و `point_entry` دفتر امتیاز را نگه می‌دارند. مجوز اجرای RPC، کنترل هویت داخل تابع و سیاست خواندن جدول سه بررسی مستقل‌اند. در [`tools/publish/admin_order_migration.sql`](../tools/publish/admin_order_migration.sql) اولویت با کلید اصلی مرتب، سپس UNIQUE غیرتهی است. [`android/app/src/admin/java/ir/metromax/online/OnlineDataProtocol.kt`](../android/app/src/admin/java/ir/metromax/online/OnlineDataProtocol.kt) برای نبود کلید قطعی یا RPC قدیمی پیش‌نمایش یک صفحه‌ای می‌دهد. پس از تغییر هم‌زمان ردیف‌ها، صفحه‌بندی offset را از ابتدا تازه کنید.

[`android/app/src/main/java/ir/metromax/online/SyncWorker.kt`](../android/app/src/main/java/ir/metromax/online/SyncWorker.kt) در هر دو نوع ساخت با شبکهٔ متصل، هنگام شروع، بازگشت برنامه، درخواست ارسال و کار دوره‌ای شش‌ساعته اجرا می‌شود. زمان اجرا به WorkManager وابسته است. ابتدا سفر و سپس امتیاز پردازش می‌شوند. `AppAccount.current` نشست را کنترل می‌کند. [`android/app/src/main/java/ir/metromax/online/PassengerSnapshot.kt`](../android/app/src/main/java/ir/metromax/online/PassengerSnapshot.kt) مالک زمان ایجاد را نگه می‌دارد. صفر فقط برای پیش از اولین مهمان است. مالک NULL مربوط به دادهٔ غیرقابل انتساب است. شناسهٔ یکسان برای تکرار امن ضروری است. دو نصب با UUID متفاوت لزوماً یک رویداد تلقی نمی‌شوند.

|پاسخ|رفتار [`android/app/src/main/java/ir/metromax/online/Submission.kt`](../android/app/src/main/java/ir/metromax/online/Submission.kt)|
|---|---|
|`accepted`|فقط شناسهٔ یکتا، صریح، متعلق به همان درخواست و مالک حذف می‌شود.|
|`rejected`|دلیل معتبر مانند `INVALID_PAYLOAD`، `INVALID_TIME`، `POLICY_DENIED` یا `ID_CONFLICT` همراه زمان ثبت می‌شود. رکورد از ارسال فعال خارج می‌شود.|
|`retry` یا تأیید مبهم|رکورد باقی می‌ماند. تأخیر از ۳۰ ثانیه تا ۱۵۳۶۰ ثانیه افزایش می‌یابد. خطای داخلی `TEMPORARY_SERVER_ERROR` است.|

`OutboxDrain` برای هر نوع تا ۱۰ دستهٔ ۵۰تایی می‌گیرد. خطاهای ۴۰۰، ۴۱۳ و ۴۲۲ می‌توانند ارسال تکی را فعال کنند. این سقف دسته با حد تلاش نسخهٔ قدیمی تفاوت دارد. `submit_rides_v2` و `submit_points_v2` خطای تبدیل ورودی را از خطای داخلی جدا می‌کنند. نمونهٔ زمان امتیاز خارج از ۴۵ روز گذشته یا بیش از ۱۰ دقیقه آینده رد می‌شود. رسید خصوصی `metromax_sync.point_receipt` برای جلوگیری از پردازش تکراری است.

**محدودیت قطعی نسخهٔ قدیمی** · در `7f72023`، پس از شکست دسته، موفقیت تکی با شناسه‌های خالی می‌تواند حذف اشتباه بسازد. پوشش قدیمی `submit_rides` و `submit_points` در صورت retry با `PT503` تراکنش درخواست را برمی‌گرداند. با وجود حفظ ردیف، پس از ده خطای تکی شرط `attempts < 10` دیگر آن را انتخاب نمی‌کند. در آزمون ایزولهٔ سفر و امتیاز، پس از برگشت سرور هر دو صفر ارسال خودکار داشتند و رکورد تازه پذیرفته شد. ارتقا مالک قدیمی را کشف نمی‌کند.

**نیازمند استقرار و آزمون محیط مقصد** · ابتدا نسخهٔ پشتیبان تعریف‌ها و ACL، آزمون ایزوله، نصب چهار تابع سازگار در تراکنش، تازه‌سازی کش PostgREST و بررسی HTTP قدیمی و پاسخ v2 لازم است. سپس انتشار مرحله‌ای اپ درجا انجام می‌شود. مهاجرت‌های Admin و ضبط مستقل‌اند. در برگشت، انتشار اپ را متوقف و نسخهٔ سازگار با Room را برگردانید. تا خروج کلاینت‌های وابسته، هر دو مسیر RPC و محافظ قدیمی را نگه دارید. برای بازگرداندن RPC مدیر [`tools/publish/admin_order_rollback.sql`](../tools/publish/admin_order_rollback.sql) موجود است. وضعیت استقرار واقعی از این بررسی معلوم نیست.

**بازیابی پیشنهادی** · ابزار خودکار هنوز وجود ندارد. ابتدا مالک اصلی هر UUID را با شاهد معتبر زمان ایجاد یا رسید همان مالک تطبیق دهید. بدون اثبات، انتساب ممنوع است. در صورت اثبات فقط رکورد متناظر در تراکنش و نشست همان مالک با همان شناسه و محتوا و حفظ شمارنده قابل بازگردانی به ارسال v2 است. بازنشانی عمومی یا واگذاری به حساب حاضر خطر افشای سفر و امتیاز اشتباه دارد. جزئیات در [`docs/REVIEW_legacy_queue.md`](../docs/REVIEW_legacy_queue.md) است.

## ساخت و آزمون

### محیط ویندوز

[`android/gradle/libs.versions.toml`](../android/gradle/libs.versions.toml) و [`android/app/build.gradle.kts`](../android/app/build.gradle.kts) مبنای نسخه‌اند. Kotlin برابر `2.3.21`، حداقل Android 9 یا API 28، `compileSdk=37` و `targetSdk=36` است. برای PowerShell از JDK 17، SDK نصب‌شده و Gradle Wrapper مخزن استفاده کنید. در اولین آماده‌سازی، دسترسی به وابستگی‌ها و کش را طبق [`docs/GRADLE_REPOSITORIES.md`](../docs/GRADLE_REPOSITORIES.md) کنترل کنید. خطای کش آفلاین معادل شکست تست نیست.

فرمان‌های زیر برای محیط مجاز توسعه‌اند. هر گروه را از ریشه آغاز کنید. کل مجموعهٔ آزمون‌ها ممکن است به‌صورت پیش‌فرض به مسیر حفاظت‌شده رجوع کند. برای ایجنت از کپی جداشدهٔ سورس مجاز بدون داده و تنظیمات خصوصی استفاده کنید. نبود ورودی را گزارش کنید و برای سبز کردن آزمون به دادهٔ ممنوع دست نزنید.

```powershell
$env:JAVA_HOME = 'D:/DevTools/jdk-17'
python tools/install_android.py --build-only
python tools/install_android.py --edition user --build-only
python tools/install_android.py --edition admin --build-only
python tools/install_android.py --check --build-only
```

[`tools/install_android.py`](../tools/install_android.py) در ویندوز از `cmd.exe` استفاده می‌کند. گزینهٔ `--check` آزمون‌های Python و JVM و Lint را پیش از ساخت اضافه می‌کند. حذف `--build-only` مسیر نصب را فعال می‌کند. جدول نام بسته‌ها و محل بایگانی در [`docs/DEVELOPMENT_SETUP.md`](../docs/DEVELOPMENT_SETUP.md) است.

```powershell
Push-Location tools
python -m unittest discover -s tests
Pop-Location
Push-Location android
.\gradlew.bat --offline --max-workers=1 :app:testUserDebugUnitTest :app:testAdminDebugUnitTest :app:lintUserDebug :app:lintAdminDebug --continue
.\gradlew.bat --offline --max-workers=1 :app:assembleUserDebug :app:assembleAdminDebug
.\gradlew.bat --offline --max-workers=1 :app:compileUserReleaseKotlin :app:compileAdminReleaseKotlin
Pop-Location
```

برای تست قراردادها، در محیط دارای `pgserver` و `psycopg`، از ریشه `python tools/publish/test_sync_isolated.py` را اجرا کنید. کلاستر موقت با توابع و نقش‌های آزمایشی ساخته می‌شود. این نتیجه جای ارزیابی HTTP، سیاست RLS واقعی یا سرویس پیامک را نمی‌گیرد.

### Replay مستقل

[`android/app/src/test/java/ir/metromax/engine/ReplayTest.kt`](../android/app/src/test/java/ir/metromax/engine/ReplayTest.kt) پوشهٔ ضبط و [`android/app/src/test/java/ir/metromax/engine/RideReplayTest.kt`](../android/app/src/test/java/ir/metromax/engine/RideReplayTest.kt) یک فایل را مصرف می‌کند. در PowerShell ابتدا `$fixtures` را به پوشهٔ نمونه‌های مجاز غیرخصوصی و `$oneRide` را به فایل مجاز موجود با مسیر مطلق خارج از دادهٔ حفاظت‌شده اختصاص دهید. اگر نمونه موجود نیست اجرا را متوقف کنید.

```powershell
if (!$fixtures -or !$oneRide) { throw 'مسیر نمونه‌های مجاز تعیین نشده است' }
Push-Location android
.\gradlew.bat --offline --max-workers=1 "-Dmetromax.rides=$fixtures" :app:testUserDebugUnitTest --tests "*ReplayTest.replayRecordedRides"
.\gradlew.bat --offline --max-workers=1 "-Dmetromax.ride=$oneRide" :app:testUserDebugUnitTest --tests "*RideReplayTest.replayOneRide"
Pop-Location
```

برای مقایسه، نسخهٔ مرجع را با `-Dmetromax.db` ثابت نگه دارید. تعداد سفر، ایستگاه، مورد ازدست‌رفته، رسیدن اشتباه، تأخیر و ایستگاه بعد را با روش یکسان مقایسه کنید. فرض ردشدهٔ JUnit آزمون موفق نیست. گزارش‌ها را در `android/app/build/test-results/` و `android/app/build/reports/` بررسی کنید.

### امضا و کنترل دستگاه

کامپایل Release صرفاً بررسی کامپایل است. در محیط مجاز مالک، فرمان `python tools/install_android.py --release --build-only` از [`tools/sign_android.ps1`](../tools/sign_android.ps1) و اطلاعات محافظت‌شدهٔ Windows DPAPI بیرون مخزن استفاده می‌کند. اثرانگشت گواهی و نسخهٔ بسته کنترل می‌شوند. در صورت نبود امضا یا مغایرت، کلید Debug را جایگزین نکنید و برنامه را برای عبور از خطا حذف نکنید.

پس از درخواست صریح نصب، دستور انتخاب دستگاه و کنترل `versionName` و `versionCode` در [`docs/ANDROID_INSTALL.md`](../docs/ANDROID_INSTALL.md) آمده است. آزمون JVM، شبیه‌ساز، نصب و آزمون روی گوشی مشخص، سفر میدانی و استقرار مستقل‌اند. اجرای عمومی `connected*AndroidTest` هنگام اتصال گوشی شخصی خطر نصب ناخواسته دارد.

## وب و توزیع

[`website/README.md`](../website/README.md) مرجع است. سایت ایستا در `website/site/` است. ورودی `website/download/` باید فقط شامل نسخه‌های مجاز برای انتشار عمومی باشد. ابزار بستهٔ `ir.metromax` و امضای تولید را بررسی می‌کند. یک APK به‌صورت مستقیم و چند نسخه در ZIP آماده می‌شوند. ورودی Admin، Debug یا فایل تغییرنام‌یافته را با تغییر نام قابل انتشار فرض نکنید.

```powershell
python -B -m unittest discover -s website/tools
python website/tools/prepare_download.py
```

فرمان دوم خروجی سایت را تغییر می‌دهد و فقط در مرحلهٔ آماده‌سازی انتشار استفاده می‌شود. Python 3.12 به بالا، JDK 17 و Build Tools 36.0.0 طبق راهنمای سایت لازم‌اند. برای Object Storage آروان محتویات پوشهٔ سایت را به ریشهٔ باکت ببرید. ابتدا فایل نسخه‌دار `website/site/download/` و دارایی‌ها، سپس `index.html` و `404.html` منتشر می‌شوند. خواندن عمومی فایل‌ها کافی است. فهرست باکت و نوشتن عمومی لازم نیست. کش HTML را کوتاه نگه دارید، فایل پیشین را تا انقضای کش حفظ و لینک دامنه و MIME فایل را آزمایش کنید. برای انتشار خودکار فقط پس از اجازهٔ مالک، طبق راهنمای سایت از `website/tools/publish_arvan.py` استفاده کنید. ابزار بستهٔ پیوندشده را پیش از HTML بارگذاری می‌کند و اندازهٔ آن را در مقصد می‌سنجد. پیوست‌های عمومی در هر دو مرحله نیازمند `--include` هستند. ترتیب دارایی‌ها در `website/tools/public_files.txt` است. اجرای ابزار محلی گواه انتشار روی آروان نیست.

## معماری ماژولار

مرجع جاری مرز Domain و Android [`docs/ARCHITECTURE_MODULARITY.md`](../docs/ARCHITECTURE_MODULARITY.md) است. هستهٔ `engine/` و `model/` مشاهده را به‌صورت `RadioSnapshot` و `GpsFix` می‌گیرد و نباید به Android وابسته شود. `PlaceLinks.parse` متن را می‌خواند؛ دنبال کردن لینک کوتاه کار `PlaceLinkResolve` است و `AppSession` آن را صدا می‌زند. نشست سفر برای سرویس ردیابی lazy می‌ماند. قابلیت جدید اگر ذاتاً مستقل از پلتفرم است، اول در همان لایه‌ها نوشته شود؛ آداپتر اندروید جدا بماند. تست مرز: `ArchitectureBoundaryTest`. موفقیت آن تست به‌تنهایی سازگاری Kotlin Common را اثبات نمی‌کند. ماژول Gradle جدید و KMP در این مرحله ساخته نشده است.

## تصمیم‌ها و شواهد

### مرز تصمیم و پیاده‌سازی

- تصمیم 2026-12-16 در AGENTS نصب را به درخواست صریح محدود می‌کند. Debug برای آزمون همگام‌سازی به همان مقصد واقعی متصل می‌شود. به همین دلیل در بررسی مستندات هیچ درخواست واقعی یا نصب لازم نیست.
- CLAUDE در ابتدای قواعد افزایش نسخه برای هر APK را ذکر می‌کند. AGENTS ساخت گونهٔ دیگر همان کد را با نسخهٔ تنظیم‌شده مجاز می‌داند. این اختلاف برای انتشار بعدی باید با مالک روشن شود. در این بازبینی هیچ نسخه‌ای تغییر نکرد.
- عبارت قدیمی «بدون GPS» فقط برای توضیح اتکای تشخیص زیرزمینی به رادیو مفید است. مستقل بودن هستهٔ آفلاین به معنی نبود کد شبکه نیست. پیشنهادهای [`docs/RELEASE_HARDENING.md`](../docs/RELEASE_HARDENING.md) و [`docs/proposals/two-apps-plan.md`](../docs/proposals/two-apps-plan.md) را با وضعیت فعلی رمزگذاری و یک ماژول دوگونه مقایسه کنید. [`docs/proposals/identity-api.md`](../docs/proposals/identity-api.md) جایگزین قرارداد جاری ورود نیست.
- برای دوره‌های قدیمی از [`docs/PROJECT_HISTORY.md`](../docs/PROJECT_HISTORY.md) آغاز کنید. «مصوب» به تصمیم طراحی اشاره دارد. موفقیت آزمون محلی یا تأیید انجام تغییرات، پذیرش میدانی و عملیاتی را اثبات نمی‌کند.

### نتایج ثبت‌شده، بدون اجرای مجدد

مبنای اعداد [`docs/REVIEW_13_FIXES.md`](../docs/REVIEW_13_FIXES.md) و [`docs/REVIEW_legacy_queue.md`](../docs/REVIEW_legacy_queue.md) و گزارش اجرای همان تغییرات است. هش‌ها کامیت تحویل آن تغییرات‌اند. آزمون‌ها روی درخت کاری پیش از ثبت کامیت اجرا شدند.

|تغییر|محیط و شاهد|حد نتیجه|
|---|---|---|
|[`system_2_part5`](https://github.com/ghavam-code/MetroMax/commit/70a212e8121171bc69578c8e91635c7727f3dade)|کپی جداشدهٔ لینوکس با JDK 17، Python و PostgreSQL موقت. User تعداد ۴۷۱ و Admin تعداد ۴۹۸ موفق، هر کدام ۱ شکست و ۶ اجرا نشده. Python هر ۶۵ موفق.|هر دو شکست `StoriesTest` مربوط به نبود فایل مرجع مجاز بود. مقایسهٔ جانبی نام داستان هم اختلاف داشت. Lint هر دو صفر خطا با ۱۶۰ و ۱۰۲ هشدار. ساخت Debug و کامپایل Release جداگانه موفق بودند.|
|[`system_2_part6`](https://github.com/ghavam-code/MetroMax/commit/4d307b393fc3e0956ceb46446e350cdd97fefd22)|آزمون هدفمند JVM در همان محیط ایزوله، هر گونه ۳۰ موفق، صفر شکست و یک اجرا نشده. PostgreSQL موقت برای خطای داخلی، ورودی نامعتبر و سازگاری RPC.|اصلاح GPS ضعیف و صف. اجرای هدفمند را به کل مجموعه تعمیم ندهید.|
|[`system_2_part7`](https://github.com/ghavam-code/MetroMax/commit/7d024093061d300cab696e4d023da5959fdec6ec)|SQLite حافظه‌ای با کوئری قدیمی و PostgreSQL ایزوله، شکست دسته و ده تلاش تکی برای سفر و امتیاز.|حلقهٔ Worker در Python مدل شد. اپ قدیمی روی گوشی اجرا نشد.|
|[`system_2_part7_2`](https://github.com/ghavam-code/MetroMax/commit/29c1a14e8f469fa709de8c4f2ec9bf1f98767f0a)|تجمیع مستندات و لینک گزارش صف در Git.|آزمون تازهٔ محصول ثبت نشده است.|
|`36c1ecd`|تغییر قواعد نادیده‌گیری Git، مبنای این مرور.|هیچ نتیجهٔ آزمون جدیدی برای محصول از مرور Markdown استنتاج نمی‌شود.|

مرجع تاریخی Replay شامل ۲۳ سفر، ۳۷۱ ایستگاه، ۴ مورد ازدست‌رفته و صفر رسیدن اشتباه بود. مجموعهٔ جداگانه ۵۱ مشاهده از ۵۱ علامت داشت. کامیت و محیط یکسان قابل احراز نبودند. برای آن اعداد مقایسهٔ جدید نداریم.

### کارهای باز

۱. **نیازمند آزمون میدانی** · پوشش ضعیف و مسیر موازی، ورزشگاه آزادی، تغییر دوطرفهٔ BRT و مترو، تماس، صفحهٔ خاموش، قطع اتصال، تکرار ایستگاه، تعویض و مقصد. برای هر مورد زمان و ترتیب رویداد را بدون شناسهٔ خصوصی ثبت کنید.

۲. **نیازمند آزمون دستگاه** · ارتقای پایگاه رمزگذاری‌شده، قطع فرایند حین خروجی، تغییر حساب، پایان نشست، اشتراک و تفاوت مجوزهای User و Admin. نصب فقط در دامنهٔ مجاز.

۳. **نامشخص در تولید** · استقرار RPC و trigger، رفتار PostgREST، تحویل آسانک، نتیجهٔ شاهکار و فایل عمومی سایت. **پیشنهادی** · ابزار بازیابی رکوردهای قدیمی با اثبات مالکیت. پیش از هر تغییر، شواهد محیط و مجوز مستقل لازم است.

## نگهداری

|چه تغییری رخ داد؟|کجا ثبت شود؟|
|---|---|
|رفتار، آستانه یا تصمیم مالک|کد و تست مربوط، سپس بخش همین راهنما و مدخل تاریخچه طبق CLAUDE. تصمیم را از نتیجهٔ آزمون جدا کنید.|
|قرارداد API، Room یا SQL|طرح مصوب، راهنمای حوزه و مسیر دقیق تابع یا مهاجرت. نسخهٔ قبل و بعد، سازگاری، ترتیب انتشار و برگشت و شاهد استقرار را بنویسید.|
|نتیجهٔ تست|گزارش تاریخ‌دار با کامیت، محیط، ورودی مجاز، نوع آزمون و شمارش موفق، شکست و اجرا نشده. گزارش قبلی را به‌عنوان نتیجهٔ امروز بازنویسی نکنید.|
|سند، دستور ساخت یا انتشار|مرجع موضوع را تغییر دهید. نمایه، لینک‌های ورودی و در صورت تغییر نقطهٔ شروع، رفتار، وضعیت یا شواهد، این فایل را هم به‌روز کنید.|

در پایان پیوندها را از پوشهٔ خود سند حل کنید. برای پیوندهای درون Vault عنوان دقیق بخش را نگه دارید. مسیر بیرونی باید از ریشه قابل کپی بماند. گراف تولیدی را دستی ویرایش نکنید.
