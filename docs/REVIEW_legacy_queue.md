# صف قدیمی MetroMax و گزارش تجمیعی اصلاحات

**نتیجهٔ مهم برای انتشار** — در نسخهٔ `7f72023` بعد از ۱۰ شکست تکی، رکورد سفر یا امتیاز در گوشی باقی می‌ماند اما با برگشت سرور خودکار ارسال نمی‌شود. ارتقا هم مالک نامعلوم را تعیین نمی‌کند. تا وقتی مالک اصلی اثبات نشده، رکورد باید بدون انتساب بماند.

## تغییرات تا system_2_part7

|کامیت|موضوع|نتیجهٔ بررسی|
|---|---|---|
|[system_2_part5](https://github.com/ghavam-code/MetroMax/commit/70a212e8121171bc69578c8e91635c7727f3dade)|۱۳ اصلاح در اندروید، پایگاه داده و ابزارهای Python|ساخت هر دو نسخه موفق بود. محدودیت‌های آزمون داستان و سفرهای ضبط‌شده در بخش شواهد آمده‌اند.|
|[system_2_part6](https://github.com/ghavam-code/MetroMax/commit/4d307b393fc3e0956ceb46446e350cdd97fefd22)|کیفیت GPS، نسخه‌بندی RPC و تفکیک خطای ورودی از خطای داخلی|در هر نسخه ۳۰ آزمون مرتبط موفق و یک آزمون اجرا نشد.|
|[system_2_part7](https://github.com/ghavam-code/MetroMax/commit/7d024093061d300cab696e4d023da5959fdec6ec)|آزمون سقف تلاش صف قدیمی و بررسی مالکیت پس از ارتقا|ارسال خودکار پس از بازگشت سرور برای هر دو نوع رکورد صفر بود. رکورد تازه پذیرفته شد.|

## راهنمای بررسی برای تیم

- [آزمون سازگاری](../tools/publish/test_sync_isolated.py) را از ریشهٔ مخزن با `python tools/publish/test_sync_isolated.py` در محیط دارای pgserver و psycopg اجرا کنید. آزمون از PostgreSQL موقت و SQLite حافظه‌ای استفاده می‌کند.
- [مهاجرت RPC](../tools/publish/sync_v2_migration.sql) و [تعریف کامل طرح](../tools/publish/schema_v2.sql) باید برای هر چهار تابع یکسان باشند. فایل مهاجرت برای ارتقای سرور موجود است.
- [انتخاب صف و مهاجرت Room](../android/app/src/main/java/ir/metromax/data/outbox/OutboxDatabase.kt)، [زمان‌بندی ارسال](../android/app/src/main/java/ir/metromax/online/SyncWorker.kt) و [پردازش پاسخ](../android/app/src/main/java/ir/metromax/online/Submission.kt) را همراه هم بررسی کنید.
- پیش از انتشار، پاسخ HTTP نسخهٔ قدیمی را از مسیر PostgREST در محیط آزمایش و ارتقای درجا را روی دستگاه آزمایشی بررسی کنید. آزمون محلی این دو مرحله را پوشش نمی‌دهد. ابزار بازیابی مالکیت هنوز ساخته نشده است.

متن زیر نسخهٔ کامل [گزارش ۱۳ اصلاح](REVIEW_13_FIXES.md) تا کامیت `7d02409` است. عبارت‌های مربوط به وضعیت گیت و نتایج آزمون در هر مرحله، وضعیت همان زمان را بیان می‌کنند.

---

# بازبینی ۱۳ اصلاح MetroMax

مبنای بررسی شاخهٔ work در 7f72023 است. تغییرات محلی‌اند. این سند نتیجهٔ آزمون‌های محدود را از پذیرش میدانی و استقرار جدا می‌کند. مسیر کامل فایل‌ها در پیوست آمده است.

## علت، تغییر و آزمون پذیرش هر مورد

|شناسه|علت و اصلاح در فایل‌های اصلی|شاهد محلی|ریسک و کنترل دستی|بازگشت|
|---|---|---|---|---|
|۱|شرط Debug در SyncWorker ارسال را قطع می‌کرد. مسیر حساب و صف در هر دو ساخت مشترک شد. UploadWorker به Admin محدود ماند.|ساخت دو گونه و SubmissionTest برای مسیر صف|روی سرور آزمایشی یک UUID را دوباره بفرستید و فقط یک اثر مالی ببینید. دو نصب با UUID متفاوت مستقل‌اند.|با نسخهٔ سازگار با Room جدید، ارسال Debug را موقتاً متوقف کنید.|
|۲|refused خطای موقت را از رد قطعی جدا نمی‌کرد. Submission و توابع submit_rides و submit_points پاسخ نسخه‌دار دارند.|test_sync_isolated.py و SubmissionTest|پاسخ ازدست‌رفته و توکن منقضی را در محیط آزمایش تکرار کنید.|تعریف قبلی RPC و مجوزها را از نسخهٔ پشتیبان برگردانید. رسیدها حفظ شوند.|
|۳|نزدیکی به ایستگاه جلوتر کافی بود. BusProgress و BrtTracker زمان، مسیر، حرکت و تأیید دوم را بررسی می‌کنند. TripTracker ترتیب انتخابی را نگه می‌دارد.|BusProgressTest و PlatformApproachTest|مسیر موازی، پیچ و تماس تلفنی را در دو جهت آزمایش کنید. ممکن است بازیابی محافظه‌کارانه دیر شود.|تغییر موتور و آزمون‌های مربوط را با هم برگردانید.|
|۴|NO_CELLS مانع نمایش مشکل GPS بود. PositionWarning برای اتوبوس اولویت و تأخیر نمایش را تعیین می‌کند. TripScreen هشدار را نمایش می‌دهد.|PositionWarningTest|حالت هواپیما، مجوز، نبود سلول و تونل را جداگانه بررسی کنید.|اتصال resolve و بنر را با هم برگردانید.|
|۵|فیلترهای متفاوت دادهٔ نامعتبر را می‌پذیرفتند. GpsQuality و GpsJamFilter ورودی و سن را بررسی می‌کنند.|PositionWarningTest و BrtTrackerTest|در قطع و وصل GPS زمان رفع هشدار را بسنجید. دقت گزارش‌شده تضمین مکان واقعی نیست.|فیلتر و مصرف‌کننده‌های آن هم‌زمان بازگردند.|
|۶|در ارسال تکی پاسخ تهی به منزلهٔ پذیرش بود. OutboxDrain فقط تأیید روشن را حذف می‌کند. AppAccount و PassengerSnapshot مالک را حفظ می‌کنند.|SubmissionTest و آزمایش SQLite|هنگام ارسال حساب عوض کنید و برنامه را ببندید. صف بدون مالک نیازمند تطبیق جداگانه است.|ارسال را متوقف و صف را حفظ کنید. از تنزل مستقیم Room خودداری کنید.|
|۷|تبدیل به str شناسهٔ نامعتبر تولید می‌کرد. intake_validation و intake رشتهٔ اصلی را پیش از درج بررسی می‌کنند.|test_pipeline.py|در فایل ترکیبی شمارنده و بقای شناسهٔ قدیمی را کنترل کنید.|نسخهٔ قبلی ابزار را فقط روی کپی اجرا کنید.|
|۸|پس از پاک‌سازی امکان از بین رفتن هویت سلول وجود داشت. intake هویت را پس از محدودسازی کنترل می‌کند.|test_pipeline.py|نمونهٔ مرزی هر فناوری و شمارندهٔ رد را بررسی کنید. دادهٔ فروشنده ممکن است قرارداد دیگری داشته باشد.|حدود را پس از بررسی نمونه در ابزار اصلاح و روی کپی بازآزمایی کنید.|
|۹|ترتیب تنها بر اولین ستون کلید بود. admin_order_migration و OnlineDataProtocol تمام کلید معتبر را به ترتیب می‌خوانند.|آزمون کاتالوگ PostgreSQL و OnlineDataProtocolTest|روی دو صفحه با مقدار اول برابر درج و حذف کنید و از ابتدا تازه‌سازی کنید.|admin_order_rollback.sql را پس از بازگشت کلاینت اجرا کنید.|
|۱۰|قطعیت امتیاز در ۳۰۰ متر به رسیدن تعبیر می‌شد. BrtTracker و SurfaceWatch هشدار را از رسیدن جدا کردند. TrackingService پیش‌آلارم هم‌زمان را بررسی می‌کند.|BusProgressTest، PlatformApproachTest و آزمون‌های سطحی|با صفحهٔ خاموش تعداد اعلان و صدای مقصد و تعویض را بسنجید. پس از مرگ فرایند تضمین عدم تکرار نداریم.|سیاست اعلان و موتور را با هم به نسخهٔ مورد تأیید برگردانید.|
|۱۱|نام ثانیه‌ای و اجرای موازی می‌توانستند خروجی را جایگزین کنند. JournalRepository رزرو پایدار و RecordingWriter انتشار انحصاری دارند.|RecordingWriterTest، SQLite و آزمون trigger|قطع فرایند، کمبود فضا و خروجی هم‌زمان دستی و Worker را روی گوشی آزمایش کنید.|کار ارسال را متوقف کنید. فایل، نشست و نشانگرها را حفظ کنید.|
|۱۲|پس از INSERT OR IGNORE شمارنده بدون شرط زیاد می‌شد. intake از rowcount استفاده می‌کند.|test_pipeline.py|دو علامت یکسان و یکی متفاوت وارد و با تعداد ردیف‌ها مقایسه کنید.|فقط گزارش را از ردیف‌های موجود بازسازی کنید.|
|۱۳|FORMAT پیش‌فرض به جای مقدار سند ثبت می‌شد. intake مقدار معتبر سند را ذخیره می‌کند.|test_pipeline.py|دو قالب را جداگانه وارد و import_batch را بررسی کنید. تاریخچه قدیمی همچنان مبهم است.|برای اصلاح تاریخچه ابتدا هش فایل اصلی را روی کپی مجاز تطبیق دهید و اختلاف‌ها را بازبینی کنید. هیچ بازنویسی تاریخی انجام نشد.|

## ۱. نسخهٔ قرارداد Outbox

در v2، accepted فهرست شناسه‌ها و rejected و retry فهرست اشیای id و reason هستند. refused برای مصرف‌کنندهٔ قبلی بازتاب ردهای قطعی است. پاسخ ناقص، نسخهٔ ناشناخته، شناسهٔ متناقض یا تکراری مجوز حذف آن رکورد نیست. تنها INVALID_PAYLOAD، POLICY_DENIED، ID_CONFLICT و INVALID_TIME باعث ثبت rejectedAt و last_error و خروج از ارسال فعال می‌شوند. خطای پیش‌بینی‌نشده در زیرتراکنش همان عضو برگشت می‌خورد. جزئیات استثنای سرور به گوشی ارسال نمی‌شود.

هر دسته حداکثر ۵۰ عضو و هر اجرا حداکثر ۱۰ دسته برای هر نوع دارد. فقط برای ۴۰۰، ۴۱۳ و ۴۲۲ دسته به درخواست‌های تکی می‌شکند. تأخیر هر ردیف از ۳۰ ثانیه با توان دو تا ۱۵۳۶۰ ثانیه است. زمان واقعی به WorkManager، شبکه و کار دوره‌ای شش‌ساعته وابسته است. این رفتار مربوط به صف جدید با مالک مشخص است. سقف ده تلاش در نسخهٔ قدیمی در بخش ۳ توضیح داده شده است. قفل فرایند و کلید یکتا مکمل هم‌اند.

## ۲. مهاجرت و ترتیب استقرار Supabase

در یک کپی آزمایشی سازگار، تعریف توابع و ACL و triggerهای فعلی را نگه دارید. با نقش مجاز به‌ترتیب فایل‌های tools/publish/sync_v2_migration.sql، admin_order_migration.sql و در صورت سازگاری جدول phone_uploads با contents از نوع jsonb، upload_retry_migration.sql را جداگانه اجرا کنید. برای هر فایل از psql با گزینهٔ -v ON_ERROR_STOP=1 و -f استفاده شود. ابتدا سمت سرور و پس از آزمون کلاینت قدیمی و جدید، برنامه منتشر شود. schema_v2.sql و admin_access.sql برای نصب کامل هستند. آن‌ها را به‌عنوان مهاجرت جزئی اجرا نکنید.

قفل تراکنشی مسافر و جدول خصوصی metromax_sync.point_receipt برای تکرار امن امتیاز هستند. برای این سه اصلاح فقط sync_v2_migration.sql لازم است. ابتدا چهار تابع و مجوزها را در یک تراکنش نصب و کش طرح PostgREST را تازه کنید. پیش از انتشار Android خطای تکی ۵۰۳ در مسیر قدیمی و پاسخ retry در مسیر جدید را در محیط آزمایش بررسی کنید. برای برگشت ابتدا انتشار برنامه را متوقف و نسخهٔ قبلی سازگار با Room را عرضه کنید. تا حضور کلاینت جدید توابع v2 را نگه دارید. برای حفظ صف نسخهٔ 7f72023 پوشش PT503 باید باقی بماند. بازگردانی کامل SQL پیشین فقط پس از خروج کلاینت‌های وابسته و آسیب‌پذیر و با بازیابی تعاریف و مجوزهای ذخیره‌شده ایمن است. برای بازگرداندن ارسال فایل در صورت نیاز فقط trigger به نام guard_recording_retry روی public.phone_uploads و سپس تابع هم‌نام را حذف کنید. هیچ فایل یا رسیدی پاک نشود. برگشت RPC قدیمی تضمین‌های جدید را کاهش می‌دهد.

## ۳. سازگاری نسخه‌ها و Room

در 7f72023 پس از شکست دسته، پاسخ موفق تکی با accepted و refused خالی باعث حذف شناسه از صف می‌شود. بنابراین submit_rides و submit_points در صورت هر retry خطای PT503 می‌دهند. کل تراکنش آن درخواست برمی‌گردد و اپ قدیمی رکورد تکی را نگه می‌دارد. سقف تلاش قدیمی همچنان می‌تواند ارسال بعدی را متوقف کند. نسخهٔ جدید مستقیماً submit_rides_v2 و submit_points_v2 را فراخوانی می‌کند و خطای موقت را در retry می‌گیرد. خطای تبدیل شناسهٔ ایستگاه یا مبلغ INVALID_PAYLOAD و زمان نامعتبر INVALID_TIME است. خطاهای داخلی حتی با همان کد خطای تبدیل، TEMPORARY_SERVER_ERROR باقی می‌مانند. محدودیت به‌روز‌رسانی اجباری نسخهٔ Release در BaseSettings تغییر نکرد.

Outbox از ۱ به ۲ با owner، due و rejectedAt می‌رود. مقدار صفر فقط برای پیش از اولین مهمان است. مالک نامعلوم نسخهٔ قدیمی و تاریخچهٔ backfill تهی می‌ماند و خودکار به حساب حاضر واگذار نمی‌شود. Journal از ۴ به ۵ با exportFile و deliveredAt تهی مهاجرت می‌کند. نشست قدیمی بدون رسید قابل انتساب خودکار پاک نمی‌شود. برای برگشت از نسخهٔ سازگار با طرح جدید یا بازیابی پشتیبان تأییدشده استفاده کنید. پاک‌کردن پایگاه راه برگشت امنی نیست.

### محدودیت قطعی صف 7f72023 پس از ده خطای ارسال تکی

در این نسخه، OutboxDao.next از شرط `attempts < 10`، ترتیب created_at و سقف ۵۰ استفاده می‌کند. در مسیر ServerResult.Failed پس از شکست دسته، نخستین خطای ارسال تکی یک تلاش ثبت می‌کند. اگر فقط همین عضو بماند، حلقهٔ همان Worker می‌تواند ۹ خطای بعدی را نیز ثبت کند. این شمارش دربارهٔ Offline یا پایان نشست نیست. PT503 مانع حذف اشتباه می‌شود، اما بعد از تلاش دهم، رکورد دیگر به RPC نمی‌رسد. بازگشت سرور، اجرای مجدد Worker و تغییر پاسخ RPC به تنهایی نمی‌توانند آن را دوباره انتخاب کنند. **در 7f72023 حفظ رکورد تضمین ارسال مجدد خودکار نیست.**

آزمون check_legacy_limit در tools/publish/test_sync_isolated.py با schema نسخهٔ ۱ در SQLite حافظه‌ای، کوئری‌های انتخاب، حذف و افزایش تلاش مطابق 7f72023 و توابع واقعی PostgreSQL موقت اجرا شد. حلقهٔ Worker در پایتون بازسازی شد. مسیر HTTP و اجرای برنامه روی دستگاه در این آزمون پوشش داده نشدند.

|نوع|شکست دسته|شکست تکی متوالی عضو معیوب|ارسال خودکار همان عضو بعد از رفع خطا|شاهد سلامت|وضعیت پس از مهاجرت|
|---|---:|---:|---:|---|---|
|سفر|۱|۱۰|۰|عضو تازه پذیرفته شد|مالک NULL و خارج از صف هر دو حساب آزمایشی|
|امتیاز|۱|۱۰|۰|عضو تازه پذیرفته شد|مالک NULL و خارج از صف هر دو حساب آزمایشی|

شناسه، محتوای اصلی و شمارندهٔ ۱۰ پیش از مهاجرت حفظ شدند. در نسخهٔ ۱ ستون مالک وجود ندارد. مهاجرت موجود به نسخهٔ ۲ رکورد را نگه می‌دارد ولی مالک را بازسازی نمی‌کند. صرف ارتقا باعث ارسال مجدد این رکوردها نمی‌شود.

### ترتیب امن انتشار و مسیر بازیابی

۱. ابتدا در محیط آزمایش و سپس هنگام انتشار مجاز، مهاجرت سرور را با حفظ RPCهای قدیمی و PT503 و توابع v2 نصب کنید. پس از تازه‌سازی کش PostgREST، پاسخ خطای مسیر قدیمی و retry مسیر جدید را بررسی کنید. حتی با این محافظ، خطر توقف پس از ده خطا تا زمان ارتقای اپ قدیمی باقی است.

۲. نسخهٔ جدید را به‌صورت ارتقای درجا منتشر کنید. از حذف برنامه، پاک‌کردن داده، صفر کردن همگانی attempts یا اتصال ردیف‌های قدیمی به مهمان یا حساب فعلی خودداری کنید. در برگشت انتشار، سازگاری Room و هر دو مسیر RPC را حفظ کنید.

۳. برای بازیابی موارد متوقف‌شده، ابتدا در یک فرایند مجاز جداگانه، UUID و نوع رویداد را با رسید معتبر سرور یا سابقهٔ قابل اعتماد ثبت مالک در زمان ایجاد همان رویداد تطبیق دهید. ورود فعلی، شناسهٔ دستگاه یا ادعای کاربر به تنهایی اثبات مالکیت نیست. اگر مالک اثبات نشد یا شواهد تعارض داشت، رکورد رمزگذاری‌شده و بدون انتساب بماند.

۴. مسیر پیشنهادی برای ابزار بازیابی آینده، پس از احراز مالک اصلی، بررسی رسید همان مالک و همان رویداد است. برای رویداد تأییدشده فقط با تأیید صریح همان شناسه تسویه انجام شود. برای مورد ارسال‌نشده، در تراکنش محلی فقط ردیف مطابق شناسه، نوع و محتوای بررسی‌شده با owner تهی و بدون رد قطعی را به مالک اثبات‌شده اختصاص دهید و due را برای ارسال مجدد تنظیم کنید. شناسه، payload و شمارنده حفظ شوند. صف جدید سقف تلاش قدیمی را اعمال نمی‌کند. تنها با نشست همان مالک از v2 ارسال کنید و در صورت تغییر حساب ارسال را متوقف کنید. خطای موقت در صف بماند و رد قطعی از جمله انقضای زمان امتیاز ثبت شود. این ابزار پیاده‌سازی نشده و هیچ رکورد واقعی بازنویسی نشده است.

## ۴. سیاست کیفیت GPS

مختصات محدود، خطای مثبت متناهی، سرعت معتبر تا ۵۵ متر در ثانیه و سن صفر تا ۱۰ ثانیه لازم‌اند. برای نزدیک‌شدن اتوبوس تا ۱۰۰ متر، رسیدن عادی و هشدار سطحی تا ۵۰ متر و بازیابی تا ۳۰ متر خطا پذیرفته می‌شود. انتخاب مسیر و فاصلهٔ سایر سکوها جای کیفیت لازم برای اعلام رسیدن یا تشخیص مبدأ را نمی‌گیرند. نمونه با خطای ۸۰ متر در مسیر انتخابی فقط می‌تواند هشدار نزدیک‌شدن بدهد. بنر اتوبوس پس از ۱۲ ثانیه اختلال نمایش و پس از ۳ ثانیه بهبود رفع می‌شود. مشکل مهم‌تر سیستم مقدم است. دادهٔ خام برای تشخیص خطا از تصمیم مسیریابی جداست.

## ۵. بازیابی ایستگاه جاافتاده

پس از وقفهٔ ۲۰ ثانیه‌ای، پنجرهٔ بازیابی ۳۰ ثانیه است. بین سه توقف پیش رو، نامزد جلوتر باید در محدودهٔ ۱۵۰ متر باشد. دو اندازه‌گیری مستقل حداکثر ۱۵ ثانیه از هم با پیشروی حداقل ۱۲ متر و حداقل به اندازهٔ خطای نمونه، سرعت ۲٫۵ تا ۴۰ متر بر ثانیه و نهایتاً فاصلهٔ حداکثر ۵۰ متر لازم‌اند. رویداد فقط برای توقف تأییدشده تولید می‌شود. نبود هندسه یا توقف طولانی بعد از قطع می‌تواند باعث عدم بازیابی شود.

## ۶. اعلان ۴۰۰ متری

پس از خروج از محدودهٔ مبدأ (۶۰ متر به‌علاوهٔ خطا)، اولین مشاهدهٔ معتبر تا ۴۰۰ متر می‌تواند هشدار بدهد. مسیر دارای هندسه از فاصلهٔ باقی‌مانده روی مسیر استفاده می‌کند. در نبود آن سنجش مستقیم محدودیت دارد. امتیاز ۸۰٪ در ۴۰۰ و ۱۰۰٪ در ۳۰۰ متر حفظ شد. رسیدن عادی به مجاورت ۵۰ متر، شواهد توقف نزدیک سکو یا عبور معتبر نیاز دارد. عبور سریع با دو نمونه در دو سوی سکو در شعاع ۱۲۰ متر، فاصلهٔ جانبی حداکثر ۲۰ متر و هشدار قبلی سنجیده می‌شود. توقف تکراری پس از ایستگاه واسط دوباره هشدار می‌گیرد. مدیریت اعلان داخل سرویس است. تشخیص زیرزمینی به GPS وابسته نشده است.

## ۷. هم‌زمانی خروجی ضبط

حداکثر ۱۰۰ نشست بسته در هر فایل با نام UUID رزرو می‌شوند. فایل موقت در همان پوشه نوشته، همگام و با hard link بدون جایگزینی منتشر می‌شود. نشانگر خروجی پس از انتشار و تحویل پس از پاسخ موفق ثبت می‌شوند. در اجرای بعدی رزرو نیمه‌کاره با همان نام بازیابی می‌شود. فایل‌سیستم فاقد hard link نیاز به بررسی دارد. جلوگیری سمت سرور از تکرار پس از قطع پاسخ به نصب trigger وابسته است. نسخه‌های قدیمی فایل فقط با نام قبلی قابل شناسایی هستند.

## ۸. اعتبارسنجی Python

رشتهٔ خالی، فقط فاصله، NUL، یونیکد نامعتبر و شناسهٔ غیرمتنی رد می‌شوند. هویت معتبر نیازمند MCC و MNC و فناوری شناخته‌شده به همراه CID یا زوج PCI و کانال در محدودهٔ همان فناوری است. صفر معتبر از مقدار ناموجود تفکیک و UMTS به WCDMA نگاشت می‌شود. سلول تشخیصی به دادهٔ آموزشی نمی‌رود. رد ردیف‌ها و علامت تکراری در شمارنده‌ها دیده می‌شوند. metroyab.export.v1 و metromax.export.v1 به همان نام ثبت می‌شوند.

## ۹. صفحه‌بندی Admin

اولویت با کلید اصلی مرتب و سپس UNIQUE کاملاً غیرتهی است. بدون آن یا در پاسخ قدیمی فقط پیش‌نمایش صفحهٔ اول ارائه می‌شود. شناسه‌های فارسی، حروف بزرگ و فاصله پشتیبانی می‌شوند. علائم خارج از فهرست مجاز رد می‌شوند. نماهای دلخواه منتشر نمی‌شوند. پیش‌نمایش محدود phone_uploads حفظ شده است. offset در برابر تغییر هم‌زمان داده تصویر ثابت نمی‌دهد. پس از درج یا حذف از صفحهٔ اول تازه‌سازی کنید.

## ۱۰. اقدامات پیش از انتشار

در محیط آزمایشی نقش‌های anon و authenticated و مدیر، RLS، بارگذاری دوباره، سقف امتیاز، مأموریت و قطع پاسخ را ارزیابی کنید. قبل از انتشار روی گوشی مجاز ارتقای پایگاه رمزگذاری‌شده، جابه‌جایی حساب و تک‌دستگاهی، Pro_For_All، محدودیت اشتراک، جابه‌جایی تب، شروع خودکار، اصلاح دوطرفهٔ مترو و BRT، ورزشگاه آزادی، هشدار مقصد و تعویض، تونل، توقف نزدیک، مسیر موازی و سفر آفلاین را بسنجید. برای هر توقف ترتیب و تعداد هشدار و رسیدن، ایستگاه بعدی و تعداد باقی‌مانده ثبت شود. اجرای میدانی و استقرار در این بررسی مجاز نبود.

## بازبینی سه اصلاح روی system_2_part5

مبنای این مرحله 70a212e است. فهرست و نتایج بخش بعد به اجرای اولیهٔ ۱۳ مورد تعلق دارند.

۱. در BrtTracker.kt شرط جایگزینی کیفیت با انتخاب مسیر حذف شد. BusProgressTest.kt هشدار در ۲۰ متری با خطای ۸۰ متر و رسیدن فقط پس از نمونهٔ دقیق را می‌سنجد. MixedRouteAuditTest.kt نمونهٔ ضعیف و معتبر را برای مبدأ و ایستگاه بعد جدا می‌کند. همراه با PlatformApproachTest و BrtTrackerTest، در هر نسخه ۲۴ تست موفق و یک آزمون ضبط واقعی به دلیل نبود ورودی مجاز اجرا نشد. عبور از آستانهٔ ۴۰۰ متر و بازیابی وقفه نیز پوشش داده شد.

۲. SyncWorker.kt از توابع v2 استفاده می‌کند. در SubmissionTest.kt هر شش آزمون در هر نسخه موفق بودند. آزمون جدید شکست دسته با ۴۰۰ و حفظ عضو موقت در ارسال تکی را برای هر دو نوع صف بررسی کرد. test_sync_isolated.py رفتار حذف نسخهٔ 7f72023 را روی پاسخ واقعی PostgreSQL مدل کرد. شکست دسته و ارسال تکی برای سفر و امتیاز، عضو موقت را در هر دو مدل صف نگه داشت. برنامهٔ قدیمی روی دستگاه یا از طریق PostgREST اجرا نشد. ترتیب استقرار و برگشت در بخش ۲ آمده است.

۳. schema_v2.sql و sync_v2_migration.sql تعاریف یکسان دارند. آزمون PostgreSQL ایزوله در test_sync_isolated.py موفق شد. شناسهٔ غیرعددی، زمان شروع، زمان بازدید، زمان امتیاز و مبلغ نامعتبر رد قطعی گرفتند. خطای عمدی اعطای پاداش و خطای 22P02 در trigger داخلی امتیاز قابل تلاش مجدد ماندند. نصب دوبارهٔ مهاجرت و تطابق متن چهار تابع نیز بررسی شد.

جمع هر نسخه ۳۰ موفق، صفر شکست و یک اجرا نشده بود. git diff --check موفق شد. استقرار، نصب، کامیت و پوش در این مرحله انجام نشد.

## شواهد اجرای محلی اولیه

آزمون‌ها از کپی جداشده در لینوکس با JDK 17 اجرا شدند. پوشهٔ حفاظت‌شدهٔ ریشه و اطلاعات اتصال و امضای خصوصی در این کپی نبودند. فایل‌های جدید و تغییرکردهٔ سورس در کپی حضور داشتند. دستور ویندوزی python tools/install_android.py --build-only به علت نبود cmd.exe شکست خورد. معادل مستقیم آن با bash gradlew --offline --max-workers=1 --continue اجرا شد.

|آزمون|قبول|شکست|ردشده از اجرا|
|---|---:|---:|---:|
|testUserDebugUnitTest|471|1|6|
|testAdminDebugUnitTest|498|1|6|
|python -m unittest discover -s tests در tools|65|0|0|
|test_sync_isolated.py در PostgreSQL موقت|1|0|0|
|مقایسهٔ طرح و حفظ ردیف در SQLite حافظه‌ای|2|0|0|

هر دو شکست از StoriesTest و نبود ../../data/seed/stations.csv است. در آزمون تشخیصی جداگانه با فهرست استخراج‌شده از metro.db، نام «امام خمینی (ره)» با «امام خمینی» داستان متفاوت بود. این جایگزین از اجرای نهایی کنار گذاشته شد. تست و مرجع داستان تغییر نکردند. انتظار PlatformApproachTest در مسیر ۳۰۰ متری عمداً تغییر کرد. در ۱۳۹ متری سکو هنوز ایستگاه قبلی و در ۴۰ متری ایستگاه بعدی انتظار می‌رود. این تغییر معیار با درخواست ۱۰ مرتبط است.

در هر نسخه SimulatedRideTest، MixedWayTest (بخش ضبط‌شده)، ReplayTest، RideReplayTest، BrtTrackerTest (ضد اختلال ضبط‌شده) و ScanStressTest به علت نبود نمونه اجرا نشدند. مرجع قبلی ۲۳ سفر، ۳۷۱ ایستگاه، ۴ مورد ازدست‌رفته، صفر رسیدن اشتباه و در مجموعهٔ جدا ۵۱ از ۵۱ بود. نتیجهٔ جدید قابل قیاس موجود نیست. آمار تاریخی ۴۶۴ و ۴۹۰ و ۶۲ موفق به‌دلیل تفاوت ورودی و افزودن آزمون، معیار مستقیم بهبود نیست.

آزمون PostgreSQL از pgserver و psycopg با نقش‌ها و توابع آزمایشی استفاده کرد. دو بار اعمال مهاجرت‌ها، رقابت چهار اتصال، خطای اجباری اعطای پاداش، تکرار مأموریت، انقضای نشست، تفکیک خطا، دسترسی مدیر، ترتیب کلید و تکرار و تعارض فایل بررسی شد. این آزمون پوشش کامل Supabase، PostgREST یا RLS نیست. SQL ارتقا در SQLite از Migration و کد تولیدی Room گرفته و ستون‌ها با schema نسخهٔ جدید مقایسه شدند. این آزمون اجرای SQLCipher روی دستگاه نیست.

graphify query، explain و path با خطای graphify: command not found مواجه شدند. graphify-out موجود نبود. وابستگی‌ها با جست‌وجوی کد بررسی شدند. ابزار نصب یا به‌روزرسانی نشد.

ساخت assembleUserDebug و assembleAdminDebug و کامپایل compileUserReleaseKotlin و compileAdminReleaseKotlin موفق شدند. سلامت فشرده‌سازی هر دو APK با unzip -tq و تطابق فایل‌های تغییریافتهٔ Android در کپی با مخزن بررسی شد. فایل Release امضاشده ساخته نشد. هشدارهای Kotlin دربارهٔ مقصد annotation و هشدار D8 مربوط به Companion در play-services-location در خروجی ساخت مشاهده شد.

Lint نسخهٔ User با ۰ خطا، ۱۶۰ هشدار و ۶ پیشنهاد و Admin با ۰ خطا، ۱۰۲ هشدار و ۶ پیشنهاد پایان یافت. اجرای ترکیبی با --continue به دلیل دو شکست StoriesTest ناموفق بود. اجرای جداگانهٔ هر شش وظیفهٔ ساخت و Lint موفق شد. git diff --check موفق بود. در بررسی خطوط جدید الگوی کلید خصوصی یا توکن واقعی پیدا نشد.

## پیوست فایل‌ها

M تغییر در فایل قبلی و ?? فایل جدید محلی است. خروجی git diff --stat برای ۴۳ فایل قبلی ۷۲۷ خط افزوده و ۳۵۶ خط حذف‌شده بود. ۱۷ فایل تازه شامل همین گزارش نیز در پچ جداگانه آمده‌اند.

```text
 M android/app/build.gradle.kts
 M android/app/src/admin/java/ir/metromax/online/AdminOnlineClient.kt
 M android/app/src/admin/java/ir/metromax/online/OnlineDataProtocol.kt
 M android/app/src/admin/java/ir/metromax/ui/online/OnlineDataViewModel.kt
 M android/app/src/admin/java/ir/metromax/ui/online/OnlineRows.kt
 M android/app/src/admin/java/ir/metromax/ui/survey/RecordingsCard.kt
 M android/app/src/admin/res/values/strings_online_data.xml
 M android/app/src/main/java/ir/metromax/AppContainer.kt
 M android/app/src/main/java/ir/metromax/data/journal/JournalDatabase.kt
 M android/app/src/main/java/ir/metromax/data/journal/JournalEntities.kt
 M android/app/src/main/java/ir/metromax/data/journal/JournalRepository.kt
 M android/app/src/main/java/ir/metromax/data/journal/RecordingFiles.kt
 M android/app/src/main/java/ir/metromax/data/outbox/OutboxDatabase.kt
 M android/app/src/main/java/ir/metromax/engine/BrtTracker.kt
 M android/app/src/main/java/ir/metromax/engine/GpsJamFilter.kt
 M android/app/src/main/java/ir/metromax/engine/RouteApproach.kt
 M android/app/src/main/java/ir/metromax/engine/SurfaceGps.kt
 M android/app/src/main/java/ir/metromax/engine/TripTracker.kt
 M android/app/src/main/java/ir/metromax/engine/detection/GpsQuality.kt
 M android/app/src/main/java/ir/metromax/notify/ArrivalAlerts.kt
 M android/app/src/main/java/ir/metromax/online/AppAccount.kt
 M android/app/src/main/java/ir/metromax/online/OnlineDatabase.kt
 M android/app/src/main/java/ir/metromax/online/RideOutbox.kt
 M android/app/src/main/java/ir/metromax/online/SyncWorker.kt
 M android/app/src/main/java/ir/metromax/online/UploadWorker.kt
 M android/app/src/main/java/ir/metromax/tracking/RideRecorder.kt
 M android/app/src/main/java/ir/metromax/tracking/SurfaceWatch.kt
 M android/app/src/main/java/ir/metromax/tracking/TrackingService.kt
 M android/app/src/main/java/ir/metromax/tracking/TrackingServiceDependencies.kt
 M android/app/src/main/java/ir/metromax/tracking/contract/TrackingState.kt
 M android/app/src/main/java/ir/metromax/ui/AppShell.kt
 M android/app/src/main/java/ir/metromax/ui/MainViewModel.kt
 M android/app/src/main/java/ir/metromax/ui/trip/TripScreen.kt
 M android/app/src/main/res/values/strings_ride.xml
 M android/app/src/main/res/values/strings_settings.xml
 M android/app/src/test/java/ir/metromax/engine/PlatformApproachTest.kt
 M android/app/src/testAdmin/java/ir/metromax/online/OnlineDataProtocolTest.kt
 M tools/metro_tools/intake.py
 M tools/metro_tools/intake_validation.py
 M tools/publish/admin_access.sql
 M tools/publish/apply_schema_v2.py
 M tools/publish/schema_v2.sql
 M tools/tests/test_pipeline.py
?? android/app/schemas/ir.metromax.data.journal.JournalDatabase/5.json
?? android/app/schemas/ir.metromax.data.outbox.OutboxDatabase/2.json
?? android/app/src/main/java/ir/metromax/data/journal/RecordingWriter.kt
?? android/app/src/main/java/ir/metromax/engine/BusProgress.kt
?? android/app/src/main/java/ir/metromax/online/PassengerSnapshot.kt
?? android/app/src/main/java/ir/metromax/online/Submission.kt
?? android/app/src/main/java/ir/metromax/tracking/PositionWarning.kt
?? android/app/src/test/java/ir/metromax/data/RecordingWriterTest.kt
?? android/app/src/test/java/ir/metromax/engine/BusProgressTest.kt
?? android/app/src/test/java/ir/metromax/online/SubmissionTest.kt
?? android/app/src/test/java/ir/metromax/tracking/PositionWarningTest.kt
?? docs/REVIEW_13_FIXES.md
?? tools/publish/admin_order_migration.sql
?? tools/publish/admin_order_rollback.sql
?? tools/publish/sync_v2_migration.sql
?? tools/publish/test_sync_isolated.py
?? tools/publish/upload_retry_migration.sql

```
