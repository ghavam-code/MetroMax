# عیب‌یابی حساب، شبکه و سفر

[[MetroMax|خانه]] · [[ReferenceSync|مرجع آفلاین]] · [[Release|ساخت و پایش]]

## حساب و داده‌های شخصی

|نشانه|اولین بررسی|رفتار مورد انتظار|
|---|---|---|
|بعد از آپدیت حساب دیده نمی‌شود|هویت بسته، امضا و [TokenRetain](../android/app/src/main/java/ir/metromax/online/TokenRetain.kt)|خطای موقت Keystore باید منتظر بماند. نبود کلید قابل بازیابی با نبود نشست فرق دارد. در وضعیت LOST تا آغاز بازیابی، نشست با مهمان جایگزین نمی‌شود|
|درخواست قبلی بعد از ورود جدید شکست می‌خورد|[AppAccount](../android/app/src/main/java/ir/metromax/online/AppAccount.kt) و [ServerApi](../android/app/src/main/java/ir/metromax/online/ServerApi.kt)|پاسخ باید متعلق به نشست جاری باشد. ۴۰۱ یا ۴۰۳ به‌تنهایی ابطال نیست. پاسخ صریح session_ended را از خطای درگاه تفکیک کنید|
|فایل ضبط باقی مانده|[UploadWorker مدیریت](../android/app/src/admin/java/ir/metromax/online/UploadWorker.kt)|پیش از بازکردن فایل، recording_allowed با نشست مالک بررسی می‌شود. دریافت مجوز به معنی ثبت موفق submit_recording نیست. فایل را برای رفع خطا پاک نکنید|

برای آزمون ارتقا، ورود به حساب یکسان روی دستگاه دوم ممکن است نشست اول را باطل کند. از حساب جداگانه استفاده کنید. دادهٔ آفلاین مرجع، تاریخچه، صف حساب و ضبط تخصصی چهار چرخهٔ نگهداری مجزا دارند.

## دسترسی به سرور

در [OnlineHostPicker](../android/app/src/main/java/ir/metromax/online/OnlineHostPicker.kt) انتخاب مسیر پنج دقیقه اعتبار دارد. پاسخ HEAD سلامت RPC را ثابت نمی‌کند. دامنهٔ اختصاصی طبق توضیح مالک در حال آماده‌سازی بوده است. در خطای ۵۰۲ مسیر مستقیم Supabase را هم بسنجید. تغییر شبکه می‌تواند انتخاب قبلی را عوض کند.

درخواست‌های POST خواندنی دارای مسیر جایگزین مشخص عبارت‌اند از `verified_reference`، `verified_offline_chunk` و `recording_allowed`. با قطع پاسخ، عملیات نوشتنی را کورکورانه تکرار نکنید. اگر دستگاه به API می‌رسد اما WorkManager منتظر اتصال مانده، [[Honor184]] را ببینید.

## تفکیک نمایش، مسیریابی و سفر

- **نقشه** · [FollowFix](../android/app/src/main/java/ir/metromax/ui/map/FollowFix.kt) زمان خود نمونه را مقایسه می‌کند. برای نقطهٔ نارنجی مختصات معتبر، دقت مثبت زیر ۱۰۰ متر و عمر حداکثر ۱۵ ثانیه لازم است. هنگام وجود هر دو، نمونهٔ جدیدتر انتخاب می‌شود و در تساوی نارنجی اولویت دارد. حرکت دوربین شاهد رسیدن نیست.
- **BRT** · [BrtPlatforms](../android/app/src/main/java/ir/metromax/model/BrtPlatforms.kt) سکوی فیزیکی را به ایستگاه منطقی نگاشت می‌کند. جست‌وجو و راهنما را با هر دو سکو بسنجید. در مسیر، ترتیب توقف، جهت و مقصد صریح سکو را حفظ کنید. برای نمونهٔ ائمه اطهار سکوهای ۱۰۵۴۰۷ و ۱۰۵۴۰۹ را جدا آزمایش کنید. نزدیکی هندسی مجوز انتقال ایمن نیست.
- **ثبت مدیریت** · [TrackingService](../android/app/src/main/java/ir/metromax/tracking/TrackingService.kt) وضعیت سفر و ثبت دستی را جدا نگه می‌دارد. برای ثبت دستی پیوسته، درخواست GPS باید تا توقف ثبت باقی بماند. صرف وجود نشست لاگ، دلیل GPS دائم نیست. توقف هر کدام را در حضور دیگری آزمایش کنید.
- **گفتگو** · در [Chat](../android/app/src/main/java/ir/metromax/chat/Chat.kt) اتاق قطار فقط پیش از expiresAt معتبر است. در [ChatHub](../android/app/src/main/java/ir/metromax/chat/ChatHub.kt) انقضا را با تعویض اتاق هم‌زمان بررسی کنید. leaveIfCurrent نباید اتاق تازه را به علت تایمر قبلی پاک کند. کنترل مشتری به‌تنهایی اثبات کنترل سرور نیست.

## انتخاب آزمون

[راهنمای metro_qa](../tools/metro_qa/README.md) را با `python tools/metro_qa/run.py --preflight` شروع کنید. برای سفر ضبط‌شدهٔ مجاز، [ride_check](../tools/ride_check.py) و سپس summary.json همان اجرا را بخوانید. در بررسی مصرف، CPU، مدت درخواست GPS و مصرف واقعی باتری را جدا گزارش کنید. اجرای ثابت یا Replay جای سفر میدانی را نمی‌گیرد.
