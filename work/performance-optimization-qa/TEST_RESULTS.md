# نتایج آزمون

پس از آخرین تغییر کد نهایی (بازگشت از آزمایش pad/پوشش به ضبط حاشیه‌ای قبلی).

## Python

از `tools/`: `python -m unittest discover -s tests` — ۱۱۰ آزمون، OK. هشدار ازپیش‌موجود نام انگلیسی مکان: `1 problems` با خروج صفر.

`check_localization.py`: passed  
`check_english_data.py`: english data ok  
`check_map_english.py`: 2075/2075

## JVM

فرمان Gradle آفلاین `--max-workers=1`.

| مجموعه | آزمون | شکست | رد |
| --- | --- | --- | --- |
| `testUserDebugUnitTest` | ۶۶۹ | ۰ | ۰ |
| `testAdminDebugUnitTest` | ۶۹۶ | ۰ | ۰ |
| `LabelSeparateTest` مسافر | ۷ | ۰ | ۰ |
| `LabelScreenFitTest` مسافر | ۱۸ | ۰ | ۰ |
| `MapViewStateTest` مسافر | ۲۱ | ۰ | ۰ |
| `AppNameResourcesTest` | ۳ | ۰ | ۰ |
| `LabelGridTest` / `NameDrawCacheTest` / `ControlRailTest` / `ChartLabelTest` | اجرا و سبز | ۰ | ۰ |

`testAdminDebugUnitTest` پس از آخرین برگشت کد با `--rerun-tasks` دوباره اجرا شد: ۶۹۶ / ۰.

## Lint و ساخت

خطا ۰. هشدار مسافر ۱۹۴ / مدیریت ۱۳۶.  
`assembleUserDebug` `assembleAdminDebug` `assembleUserDebugAndroidTest` `assembleAdminDebugAndroidTest` موفق.  
`assembleUserRelease` `assembleAdminRelease` برای اندازهٔ بدون امضا موفق؛ نصب نشد.

هشدارهای کامپایلر Kotlin تکراری و ازپیش‌موجود بودند.

## امولاتور `MetroMax_API36` روی پورت ۵۵۸۰

بسته Debug ۱٫۱٫۱۵۷ / ۱۶۲. `connected*AndroidTest` اجرا نشد چون گوشی وصل بود.

| آزمون | نتیجه |
| --- | --- |
| `MapControlBoundsTest` مسافر و مدیریت | قبول، ۲+۲ |
| `LanguageScreenTest` | قبول، ۳+۳ |
| `LanguageCoverTest` | قبول، ۲+۲ |
| `AppNameLocaleTest` | قبول، ۱+۱ |
| `LayoutAuditTest` فارسی قلم ۱٫۰ و ۱٫۳ مسافر | OK، serious=11 |
| `LayoutAuditTest` انگلیسی قلم ۱٫۰ و ۱٫۳ مسافر | OK، serious=7 |
| `LayoutAuditTest` فارسی قلم ۱٫۰ و ۱٫۳ مدیریت | OK، serious=11 |
| `LayoutAuditTest` انگلیسی قلم ۱٫۰ و ۱٫۳ مدیریت | OK، serious=7 |
| `MapVisualTest` / Golden | اجرا نشد؛ معیار پذیرش نبود |

CLIP تراشهٔ خط در فارسی شناخته‌شده است. در گزارش انگلیسی LayoutAudit هنوز `'خط ۱'` آمده؛ روی گوشی واقعی راهنمای انگلیسی `Line 1` نشان داد. آزمون زبان Compose را عوض می‌کند و `AppLocale.current` را نه.

گفتگوی فارسی قلم ۱٫۳ هنوز CLIP ابزار دارد؛ تصویر `user-fa-chat-1.3.png` متن تب را کامل نشان می‌دهد.  
نمودار سفر انگلیسی در امولاتور خالی بود چون سفری ثبت نشده؛ `ChartLabelTest` کوتاه شدن Wednesday را می‌سنجد.

## اجرا نشده

Golden، Macrobenchmark، سفر واقعی، LayoutAudit همهٔ ۷ اندازه، آزمون نشت روی Android 9.
