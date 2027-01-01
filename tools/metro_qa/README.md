# آزمون تکرارپذیر مسافر و مدیریت

از ریشه مخزن و با Python 3.12، JDK 17، Android SDK، Gradle دارای وابستگی‌های آفلاین و ADB اجرا شود. برای شبیه‌سازی SQL به psycopg و pgserver نیاز است. PostgreSQL در پوشه موقت مستقل ساخته می‌شود. هیچ رمز واقعی لازم نیست.

    python tools/metro_qa/run.py --list
    python tools/metro_qa/run.py --preflight
    python -m unittest discover tools/metro_qa
    python tools/metro_qa/run.py --suite all
    python tools/metro_qa/run.py --suite all --resume
    python tools/metro_qa/run.py --suite network
    python tools/metro_qa/run.py --suite chat
    python tools/metro_qa/run.py --suite update

سه مجموعهٔ شبکه، چت و آپدیت از آزمون‌های واقعی Gradle هر دو Debug استفاده می‌کنند. نبود فایل محلی سرویس‌های گوگل را تنها برای ساخت مستقل با --without-firebase مدیریت کنید. برای مخزن Maven محلی اختیاری از --init-script FILE استفاده کنید. در صورت شکست، گزارش XML در android/app/build/test-results و دستور مستقیم Gradle با فیلترهای JVM داخل run.py مرجع است. --resume فقط روی همان محیط و با همان وابستگی‌ها استفاده شود. تغییر ورودی‌های شناخته‌شده نتیجهٔ قبلی را باطل می‌کند. پس از اجرای فیلترها، برای شمارش کامل آزمون‌ها هر دو وظیفهٔ test را بدون فیلتر اجرا کنید.

## A1 تا A3 با حضور اپراتور

    python tools/metro_qa/run.py --suite trip --interactive --duration 1800 --serial SERIAL
    python tools/metro_qa/run.py --suite notification --interactive --duration 300 --serial SERIAL

روی دستگاه آزمایش، نسخهٔ Debug را خودتان باز کنید. سفر را با مجوز مکان و اعلان شروع کنید. وقتی اعلان دیده شد YES وارد کنید. در سناریوی دوم فقط کارت سفر را با Swipe ببندید و در صورت موفقیت تأیید کنید. اگر قابل حذف نیست پاسخ NO بدهید. صفحه را خاموش کنید. پس از نمونه‌برداری سفر را دستی لغو کنید. این فرمان‌ها گوشی را باز، پاک یا تنظیم نمی‌کنند. هیچ ضبط یا ارسال مدیریتی را شروع نمی‌کنند. انتخاب مدیریت با --edition admin ممکن است. ثبت دستی هم‌زمان نتیجه آزمون توقف سرویس را نامعتبر می‌کند.

در آزمون بدون کابل، قبل و بعد از سفر واقعی روی Debug از فرمان زیر استفاده کنید. گزارش داخلی RunHealth در پایان سفر خوانده می‌شود و زمان، شمار نمونه تاریک، بیشترین فاصله و وضعیت ثبت می‌شود. این فرمان برای اجرای بدون اتصال حین سفر مناسب است ولی به‌تنهایی مسیر حرکت، دیده‌شدن اعلان یا رسیدن واقعی را ثابت نمی‌کند.

    python tools/metro_qa/run.py --collect --serial SERIAL

رفتار Force Stop با Swipe متفاوت است. برای آزمون عادی از Force Stop استفاده نکنید. اگر نسخه سازنده قالب dumpsys متفاوتی دارد، خروجی BLOCKED یا FAILED را با وضعیت واقعی تطبیق دهید. شمار GPS تاریخی است و زمان آخرین دریافت واقعی آنتن یا مصرف باتری نیست. آمار CPU بر پایه پنجره سیستم است.

## A4 و انتشار

network حلقهٔ HTTP واقعی را با اتصال‌های ساختگی JVM بررسی می‌کند. local_db.py تابع اصلی SQL را با نقش و حساب مصنوعی تست می‌کند. هیچ فایل واقعی یا درخواست زنده به Supabase ارسال نمی‌شود. آزمون انتهابه‌انتهای WorkManager و صف روی دو سرور آزمایشی جدا لازم است.

خروجی‌های محلی JSON و Markdown در work/metro-qa-runs قرار دارند. کد خروج ۰ موفق، ۱ شکست و ۲ اجرای ناقص است. اجرای all بدون --interactive عمداً دو سناریوی گوشی را NOT RUN اعلام می‌کند. مواردی که نیاز به مشاهده دارند خودکار موفق اعلام نمی‌شوند. هیچ APK از طریق این ابزار نصب نمی‌شود.

## کنترل خروجی‌های محلی

پس از ساخت هر دو Debug و User Release با Android SDK 36.0.0 دستور زیر نسخهٔ واقعی، شناسه، مجوز نصب، مجوزهای مکان، فایل‌های پایه، نشانگرهای مدیریت، کلاس‌های Room، اندازه و SHA-256 را می‌سنجد.

    python tools/metro_qa/build_check.py

برای بررسی اضافهٔ فایل رسمی با گواهی تولید از --signed PATH استفاده کنید. اجرای بدون این گزینه به معنی تأیید امضای تولید نیست. خروجی R8 و APK باید از همان ساخت باشند.


## ادامهٔ آزمون ساخت ۱۸۲ روی ویندوز

برای سفر بدون کابل، ابتدا Debug مسافر و مجوز اعلان را بررسی کنید. از داخل برنامه سفر را شروع کنید و کارت سفر را ببینید. پیش از جدا کردن کابل و پس از اتصال دوباره، پیش از شروع سفر بعدی، این فرمان را اجرا کنید.

    python tools/metro_qa/run.py --collect --serial SERIAL

خروجی‌های after-trip در work/metro-qa-runs شامل آخرین RunHealth و نمونهٔ لحظه‌ای هستند. زمان فعالیت، تعداد بررسی در تاریکی، PID، بیشترین فاصله و وضعیت پایان را مقایسه کنید. این نمونه‌ها مسیر حرکت و تداوم لحظه‌به‌لحظهٔ اعلان را اثبات نمی‌کنند. آزمون حذف اعلان و سفر ۱۸۰۰ ثانیه‌ای را در دو سفر جدا اجرا کنید.

    py -3.12 tools/metro_qa/restore_check.py ARCHIVE --bin PG_BIN
    py -3.12 tools/metro_qa/chat_db.py --bin PG_BIN
    python tools/metro_qa/manifest_preview.py SIGNED_APK --expected missing

فقط برای کلید غایب از missing استفاده کنید. دو فرمان اول PostgreSQL مستقل لازم دارند. فرمان سوم روی کپی موقت فقط پیش‌نمایش سایت و تنظیم را اجرا می‌کند.

    python tools/metro_qa/update_probe.py build PRIVATE_FOLDER
    python tools/metro_qa/update_probe.py serve PRIVATE_FOLDER
    adb -s SERIAL reverse tcp:8412 tcp:8412
    adb -s SERIAL install -r PRIVATE_FOLDER/182.apk
    adb -s SERIAL shell am start -n ir.metromax.updateqa/ir.metromax.update.UpdateProbe

پوشهٔ تازه و خصوصی خارج مخزن، JDK 17، cryptography و AVD یک‌بارمصرف Metro182QA لازم است. سرور را باز بگذارید. نسخهٔ دوم فقط در آزمایش ۱۸۳ است. با بستن پنجره و توقف فرایند آزمایشی هنگام دریافت، Range غیرصفر و حفظ نشان ۱۸۲ پس از نصب را کنترل کنید. کلید و گواهی آزمایشی را منتشر نکنید.

    python tools/metro_qa/android_lab.py PRIVATE_FOLDER --serial SERIAL

قبل از این فرمان روی همان شبیه‌ساز حالت هواپیما را فعال و وای‌فای را خاموش کنید. به APKهای assembleAdminDebug و assembleAdminDebugAndroidTest و سرور محلی بالا نیاز دارد. به گوشی شخصی متصل نمی‌شود.
