# گزارش بستن کار انگلیسی — MetroMax 1.1.157

تاریخ: ۲۴ دسامبر ۲۰۲۶  
نسخه: `versionName 1.1.157` / `versionCode 162`  
پایه: `0d64913 final_add_english`  
بدون commit، بدون انتشار، بدون نصب Release.

## خلاصه

نام هر دو برنامه در منبع پیش‌فرض فارسی و غیرقابل‌ترجمه شد: مسافر «مترومکس»، مدیریت «مترومکس مدیریت». رونویسی انگلیسی `app_name` و `oem_app_name` برداشته شد. روی گوشی واقعی Launcher، App Info، رابط فارسی و انگلیسی، منو و کارت نسخه همین نام‌ها را نشان دادند.

نقشه: جداسازی نام‌های متراکم، رزرو جای واقعی دکمه‌های بزرگ‌نمایی/تنظیمات، کنار رفتن نام از هالهٔ بزرگ‌تر، ماندن نام روی فلش قطار، و حفظ zoom/pan زنده و سفر. سفر واقعی شروع نشد.

کارایی نقشه پس از آخرین APK اندازه‌گیری شد و با عدد قبل یکی نشد. Golden عوض نشد. `website2/assets/js/site.js` فقط گزارش شد و برنگشت.

## فایل‌های کد

نام برنامه: `user`/`admin` `strings.xml` و `values-en`، `oem_app_name`، `LocalizationConsistencyTest`، `AppNameResourcesTest`، `AppNameLocaleTest`.

نقشه: `LabelSeparate.kt`، `LabelScreenFit.kt`، `MapDrawing.kt`، `MapLabels.kt`، `MapButtons.kt`، `MetroMap.kt`، `MapViewState.kt`، `TerminalClockLayer.kt`، `WayMap.kt`، آزمون‌های JVM مربوط.

عوض نشد: seed، `metro.db`، مختصات، مسیریابی، جدول حرکت، منطق GPS، طلایی‌ها، نسخه.

## گوشی

Debug مسافر و مدیریت ۱.۱.۱۵۷ در ۲۰:۴۹ نصب شد. زبان سامانه `en-IR` ماند. پس از QA زبان برنامه فارسی، تم تاریک، شهر تهران، قلم ۱٫۰، نام ایستگاه و قطار روشن برگشت. لایهٔ BRT در آخرین نمای کلی خاموش بود.

جزئیات در فایل‌های کنار همین گزارش است.

## مسیر

`work/english-final-closure-qa/`  
ZIP: `work/english-final-closure-qa.zip`
