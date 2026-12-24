# آزمون‌های debug8

فرمان‌ها از ریشه یا از `tools/` اجرا شدند. نتیجهٔ واقعی:

| بررسی | نتیجه |
|---|---|
| `python -m unittest discover -s tests` | ۱۱۰ آزمون، OK |
| `python tools/check_english_data.py` | english data ok |
| `python tools/check_station_export.py` | ۴۹۶ / ۴۹۵ / ۵۲۴۰ بیرون |
| `python tools/check_localization.py` | passed |
| `python work/debug8-verify-export.py` | export ok؛ ۷۱ الگوی رسمی؛ فقط `name_en` ۵۲۰۲ عوض شد |
| `python work/debug8-verify-basemap.py` | هندسه و نام فارسی ماند |
| `website/tools/decode_basemap.py` | هر پنج شهر خوانده شد |
| JVM `testUserDebugUnitTest` | ۶۲۸ / ۰ شکست |
| JVM `testAdminDebugUnitTest` | ۶۵۵ / ۰ شکست |
| Lint User Debug | ۰ خطا |
| Lint Admin Debug | ۰ خطا |
| LayoutAudit فارسی | serious=33 |
| LayoutAudit انگلیسی پس از زبان | serious=23 |
| MapVisualTest | جغرافیایی گذشت؛ schematic_opening ۰٫۶۳٪ |

Gradle کامل و نصب Debug پیش از این گزارش انجام شده بود. Release ساخته یا نصب نشد.
