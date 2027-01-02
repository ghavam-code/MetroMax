# ساخت، پایش و انتشار برنامه

[[MetroMax|خانه]] · [[ReferenceSync|انتخاب بین داده و APK]] · [[Operations|حساب و شبکه]]

## سه کنترل مستقل

|کنترل|منبع|اثر|
|---|---|---|
|نسخهٔ برنامه|[Gradle برنامه](../android/app/build.gradle.kts)|در تحویل نرم‌افزاری تازه، Patch و versionCode هر دو ویرایش فقط یک بار بالا می‌روند|
|پیشنهاد به‌روزرسانی داخلی|[BaseSettings](../android/app/src/main/java/ir/metromax/online/BaseSettings.kt) و [AppUpdate](../android/app/src/main/java/ir/metromax/update/AppUpdate.kt)|کلید دقیق `last_Version_avaible_for_updateing` و `https://metromaxiran.ir/update.json`|
|نسل اطلاعات آفلاین|[[DataRelease]]|مستقل از زمان‌بندی بررسی APK و حداقل نسخهٔ اجباری برنامه|

فقط User Release با شناسهٔ `ir.metromax` واجد نصب داخلی است. [UpdatePolicy](../android/app/src/main/java/ir/metromax/update/UpdatePolicy.kt) فاصلهٔ موفق دو ساعت و حداقل فاصلهٔ تلاش یک دقیقه را می‌سنجد. بازگشت ساعت هم لحاظ می‌شود. در [UpdateFeed](../android/app/src/main/java/ir/metromax/update/UpdateFeed.kt) اعلان کانال جداگانه دارد. امکان نمایش اعلان لزوماً به معنی مجاز بودن نصب در سفر نیست.

## چک‌لیست تحویل

- [راهنمای ساخت](../docs/DEVELOPMENT_SETUP.md) و [قواعد مالک](../AGENTS.md) را بخوانید. برای تولید فایل بدون نصب از `python tools/install_android.py --release --build-only` استفاده کنید. برای آزمون حضوری فقط پس از شناسایی گوشی هدف، `python tools/install_android.py --release --edition user --serial SERIAL` را اجرا کنید. نصب مدیریت مجوز مستقل لازم دارد.
- امضا، شناسه، نسخه، نبود فایل خام مرجع، حفظ حساب و اجرای آفلاین را کنترل کنید. نصب روی نسخهٔ قبلی با امضای یکسان شرط لازم است. امضا به‌تنهایی ماندگاری نشست سرور را اثبات نمی‌کند.
- وضعیت چهار کنترل دستگاه در productFlavors را قبل از توزیع به مالک گزارش دهید. در بازبینی ساخت ۱۸۴ هر چهار مقدار مسافر false بودند. آن‌ها در اختیار مالک‌اند. نصب آزمایشی به معنی تأیید انتشار عمومی نیست.
- برای بررسی بدون انتشار، `python website/tools/update_manifest.py --dry-run` را اجرا کنید. پس از مجوز جدا، ابتدا APK امضاشدهٔ مسافر را بارگذاری و از مسیر عمومی بازخوانی کنید. سپس Manifest را منتشر و بازخوانی کنید. تنها در پایان با [update_release.py](../tools/publish/update_release.py) تنظیم نسخه را به‌روزرسانی کنید. APK مدیریت هرگز وارد این مسیر نمی‌شود.
- هنگام آزمون نصب، ادامهٔ دریافت، فایل ناقص، لغو کاربر، سفر فعال، امضای متفاوت و نسخهٔ پایین‌تر را جدا بررسی کنید. SHA-256، نام بسته، نام و کد نسخه و گواهی امضای APK را تطبیق دهید. امضای APK با امضای بسته‌های داده دو سازوکار جداست.

## Firebase

[gradle.properties](../android/gradle.properties) به‌صورت عادی enabled است. گزینهٔ Gradle با مقدار `-PmetroFirebase=off` ساخت مستقل را نگه می‌دارد. وجود SDK و فعال بودن ارسال دو وضعیت جدا هستند. مقدار محلی پیش‌فرض firebase_reports صفر است. [Monitor](../android/app/src/firebase/java/ir/metromax/monitoring/Monitor.kt) تغییر تنظیم را دنبال می‌کند. جمع‌آوری خودکار Crashlytics را خاموش می‌گذارد و ارسال یا حذف گزارش‌های معوق را کنترل می‌کند. Performance مطابق وضعیت تنظیم می‌شود.

از [راهنمای اتصال](../tools/firebase/CONNECT.md) و [ابزارها](../tools/firebase/README.md) شروع کنید. نخست `python tools/firebase/connect.py probe` سپس با دسترسی معتبر status و crashes را بررسی کنید. Trace را جداگانه در کنسول تطبیق دهید. موفقیت Build یا اتصال اثبات دریافت گزارش نیست. نگاشت R8 را برای همان بسته و ساخت نگه دارید. بارگذاری نیاز به مجوز همان نسخه دارد. اطلاعات حساب، موقعیت، آنتن واقعی، فایل تنظیمات خصوصی، کلید و گزارش خام را وارد Vault نکنید.
