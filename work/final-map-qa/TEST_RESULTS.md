# نتایج آزمون

## Python

از `tools/`: `python -m unittest discover -s tests`  
۱۱۰ آزمون، OK. یک پیام طبقه‌بندی از پیش موجود: `1 problems` کنار بررسی نام انگلیسی مکان؛ خروج صفر.

## JVM

پس از اصلاح clip تابلو هنگام draw:

| مجموعه | آزمون | شکست |
| --- | --- | --- |
| `testUserDebugUnitTest` | ۶۵۱ | ۰ |
| `testAdminDebugUnitTest` | ۶۷۸ | ۰ |
| `LabelScreenFitTest` در هر دو | ۱۸ | ۰ |

فرمان: Gradle آفلاین، `--max-workers=1`، user+admin unit + lint. `BUILD SUCCESSFUL`.

## Lint

خطا ۰. هشدار مسافر ۱۹۳ / راهنما ۷. هشدار مدیریت ۱۳۵ / راهنما ۷.

## امولاتور

- `MapVisualTest`: فوکوس و مسیر گذشتند؛ گشایش جغرافیایی و شماتیک رد. جزئیات در `GOLDEN_IMAGE.md`.
- `LayoutAuditTest` بخش‌های live و trip: مورد جدی ۰. CLIP شناخته‌شدهٔ تراشهٔ خط راهنما مثل قبل.

## گوشی

Debug مسافر و مدیریت ۱.۱.۱۵۷ نصب و اجرا شد. سناریوهای نقشه، زبان، تم، سفر پیش‌نمایش، پیمایش، force-stop انجام شد. سفر واقعی شروع نشد.

شروع سرد پس از force-stop: `TotalTime` ۹۰۸ ms.

Crash مترومکس در بافر crash نبود. فایل ANR موجود مال ۴ دسامبر است.

## آنچه در این نوبت دوباره اجرا نشد

MapVisual و LayoutAudit پس از نصب گوشی دوباره روی امولاتور اجرا نشدند؛ نتیجهٔ همان اجرای پس از اصلاح برچسب است. اصلاح بعدی فقط clip تابلو هنگام draw بود و JVM/lint بعد از آن سبز ماند.
