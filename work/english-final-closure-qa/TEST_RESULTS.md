# نتایج آزمون

پس از آخرین تغییر کد.

## Python

از `tools/`: `python -m unittest discover -s tests`  
۱۱۰ آزمون، OK. پیام از پیش موجود: `1 problems` کنار بررسی نام انگلیسی مکان؛ خروج صفر.

`check_localization.py`: passed  
`check_english_data.py`: english data ok  
`check_map_english.py`: 2075/2075

## JVM

| مجموعه | آزمون | شکست |
| --- | --- | --- |
| `testUserDebugUnitTest` | ۶۶۲ | ۰ |
| `testAdminDebugUnitTest` | ۶۸۹ | ۰ |
| `AppNameResourcesTest` هر دو | ۳ | ۰ |
| `LabelSeparateTest` هر دو | ۷ | ۰ |
| `LabelScreenFitTest` هر دو | ۱۸ | ۰ |
| `MapViewStateTest` هر دو | ۲۰ | ۰ |
| `LocalizationConsistencyTest` هر دو | ۱ | ۰ |

فرمان: Gradle آفلاین `--max-workers=1` به‌همراه lint و assemble Debug و AndroidTest. `BUILD SUCCESSFUL in 15m 20s`.

## Lint

خطا ۰. هشدار مسافر ۱۹۳ / مدیریت ۱۳۵.

## امولاتور `MetroMax_API36`

بسته Debug ۱.۱.۱۵۷ / ۱۶۲.

| آزمون | نتیجه |
| --- | --- |
| `LanguageScreenTest` مسافر و مدیریت | قبول، ۳+۳ |
| `LanguageCoverTest` مسافر و مدیریت | قبول، ۲+۲ |
| `AppNameLocaleTest` مسافر و مدیریت | قبول، ۱+۱ |
| `MapVisualTest` مسافر | رد؛ جزئیات در `GOLDEN_IMAGE.md` |
| `LayoutAuditTest` فارسی ۱٫۰ و ۱٫۳ مسافر | اجرا شد؛ serious=11 |
| `LayoutAuditTest` انگلیسی ۱٫۰ و ۱٫۳ مسافر | اجرا شد؛ serious=8 |
| `LayoutAuditTest` فارسی ۱٫۰ و ۱٫۳ مدیریت | اجرا شد؛ serious=11 |
| `LayoutAuditTest` انگلیسی ۱٫۰ و ۱٫۳ مدیریت | اجرا شد؛ serious=8 |

CLIP شناخته‌شدهٔ تراشهٔ خط راهنما مثل قبل است. علاوه بر آن: گفتگوی فارسی در قلم ۱٫۳ چهار CLIP؛ نمودار سفر انگلیسی در قلم ۱٫۳ CLIP برای `Wednesday`. آزمون بدون `strict` سبز ماند.

عنوان امولاتور با زبان سامانه `en-US` و `fa-IR` برای هر دو بسته فارسی ماند.

## گوشی

Debug هر دو نسخه نصب و اجرا شد. سناریوهای ۱–۲۰ بدون سفر واقعی. زبان سامانه عوض نشد.
