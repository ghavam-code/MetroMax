# ساخت و نصب مترومکس در ویندوز

> **راهنمای جاری** · آخرین تغییر پیش از سامان‌دهی 2026-12-14 · [نمایهٔ مستندات](DOCUMENTATION_INDEX.md)
> فرمان‌های مرجع ساخت، امضا و چهار گونهٔ خروجی

از ریشهٔ مخزن در PowerShell اجرا کنید. این فرمان‌ها روی رایانهٔ محلی اجرا می‌شوند و به ایجنت یا توکن هوش مصنوعی نیاز ندارند.

**بدون مجوز نصب** به همهٔ فرمان‌های جدول `--build-only` اضافه کنید. `--check` به‌تنهایی جلوی نصب را نمی‌گیرد.

| خروجی | فرمان ساخت و نصب |
|---|---|
| هر دو دیباگ | `python tools/install_android.py` |
| دیباگ مسافر | `python tools/install_android.py --edition user` |
| دیباگ مدیریت | `python tools/install_android.py --edition admin` |
| هر دو ریلیز | `python tools/install_android.py --release` |
| ریلیز مسافر | `python tools/install_android.py --release --edition user` |
| ریلیز مدیریت | `python tools/install_android.py --release --edition admin` |

- با افزودن `--build-only` فقط APKهای انتخابی در `dist/` بایگانی می‌شوند و نیازی به گوشی نیست.
- برای انتخاب یک گوشی از میان چند دستگاه، `--serial SERIAL` را اضافه کنید. شماره را از `adb devices` بردارید. در حالت پیش‌فرض یک گوشی مجاز باید متصل باشد.
- گزینهٔ `--check` آزمون‌های پایتون، تست‌های واحد دیباگ و Lint دیباگ هر دو نسخه را پیش از ساخت اجرا می‌کند. آزمون رابط روی گوشی جداست.
- هنگام ارتقا، اسکریپت از `adb install -r` استفاده می‌کند و نام و کد نسخه را از روی گوشی می‌خواند. اگر نصب یکی ناموفق بود، پس از رفع خطا می‌توانید همان نسخه را با `--edition` دوباره اجرا کنید. نصب دو برنامه یک تراکنش واحد نیست.

## پیش‌نیازها و امضا

پروژهٔ `android` را با JDK 17 باز کنید. اسکریپت از Gradle آفلاین، وابستگی‌های ذخیره‌شده، Android SDK و Build Tools نسخهٔ 36.0.0 استفاده می‌کند. در رایانهٔ دیگر مسیرهای `ANDROID_HOME`، `JAVA_HOME` و `PATH` برای adb را تنظیم کنید.

برای انتشار جدید در `android/app/build.gradle.kts` مقادیر `versionName` در سری 1.1.x و `versionCode` افزایشی و تاریخ `expiresOn` تهران را بررسی کنید. ساخت چند گونه از یک نسخه نیازی به تغییر شماره ندارد.

دیباگ از کلید محلی اندروید و مرجع همراه برنامه استفاده می‌کند. ریلیز از R8 و مرجع سرور استفاده می‌کند. خروجی خام Gradle برای ریلیز بدون امضا است. اسکریپت پایتون با کمک `tools/sign_android.ps1` فایل را با کلید `metromax-release` امضا می‌کند. فایل‌های `MetroMax-Release.jks` و `MetroMax-Release.dpapi` باید در پوشهٔ `.android` کاربر ویندوز صاحب کلید باشند. رمز در فرمان، مخزن یا گزارش نوشته نمی‌شود. در صورت خطای امضا، برنامه را حذف نکنید. گواهی باید با اثرانگشت کامپایل‌شدهٔ `metromaxReleaseSignerSha256` و نسخهٔ قبلی گوشی منطبق باشد.

در این بازبینی `minSdk=28` (Android 9)، `compileSdk=37` و `targetSdk=36` هستند. منبع [کاتالوگ نسخه‌ها](../android/gradle/libs.versions.toml) و [تنظیمات app](../android/app/build.gradle.kts) است. [انتخاب دستگاه و کنترل نسخه](ANDROID_INSTALL.md) را تنها پس از مجوز نصب دنبال کنید.

| گونه | شناسهٔ نصب | پیشوند فایل در dist |
|---|---|---|
| userDebug | ir.metromax.debug | MetroMax-Debug |
| adminDebug | ir.metromax.admin.debug | MetroMax-Admin-Debug |
| userRelease | ir.metromax | MetroMax |
| adminRelease | ir.metromax.admin | MetroMax-Admin |

نسخهٔ مدیریت فقط برای مالک است. فایل آن را منتشر نکنید. دیباگ و ریلیز فضای ذخیره‌سازی جدا دارند. ورود به حساب مسافر در نسخهٔ دیگر، نشست قبلی را باطل می‌کند.
