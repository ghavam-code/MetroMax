# آزمون‌های debug9

فرمان‌ها از ریشه یا از `tools/` اجرا شدند. نتیجهٔ واقعی همین بازبینی:

| بررسی | نتیجه |
|---|---|
| `python -m unittest discover -s tests` از `tools/` | ۱۱۰ آزمون، OK |
| `python tools/check_english_data.py` | english data ok |
| `python tools/check_station_export.py` | ۴۹۶ / ۴۹۵ / ۵۲۴۰ بیرون |
| `python tools/check_map_english.py` | ۲۰۷۵ / ۲۰۷۵ |
| `python tools/check_localization.py` | passed |
| `python tools/reference_dry_run.py` | gzip 91400، sha256 `ef3f04ca…d2100`، چیزی منتشر نشد |
| `python tools/audit_english_names.py` | ۴۹۶ ایستگاه، owner review 0 |
| `python tools/audit_english_guide.py` | ۶۲۶ مکان، ۱۲۱ خدمت، ۲۳ داستان |
| `python work/debug9-english-final/compat_local.py` | خوانندهٔ قدیمی و نام فارسی ماند |
| `website/tools/decode_basemap.py` | هر پنج شهر خوانده شد |
| JVM `testUserDebugUnitTest` | ۶۳۳ / ۰ شکست |
| JVM `testAdminDebugUnitTest` | ۶۶۰ / ۰ شکست |
| Lint User Debug | ۰ خطا، ۱۹۳ هشدار، ۷ نکته |
| Lint Admin Debug | ۰ خطا، ۱۳۵ هشدار، ۷ نکته |
| ساخت Debug هر دو ویرایش | موفق |
| LayoutAudit فارسی | serious=33 |
| LayoutAudit انگلیسی پس از زبان و اصلاح برچسب نمودار | serious=24 |
| MapVisual فارسی، مقایسه با طلایی | جغرافیایی ۰٫۰۰۰٪ / ۰٫۰۷۵٪ / ۰٫۰۷۵٪؛ schematic_opening ۰٫۶۳۴٪ |
| ReferenceActivationTest | روی شبیه‌ساز اجرا شد؛ خروجی instrument در این پوشه ذخیره نشد |

ممیزی چیدمان بدون `-e strict true` حتی با serious>0 نتیجهٔ OK می‌دهد. طبقه‌بندی هشدارها در `LAYOUT.md` است.

نصب Debug روی گوشی با `python tools/install_android.py` انجام شد. پس از آزمون، هر دو بسته روی دستگاه `1.1.157` (162) بودند. Release ساخته یا نصب نشد.
