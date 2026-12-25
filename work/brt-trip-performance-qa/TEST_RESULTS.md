# نتایج آزمون

## پایتون و زبان

- Python: 110 tests OK
- check_localization.py: Passed
- check_english_data.py: Passed
- check_map_english.py: 2075/2075

## JVM پس از آخرین تغییر کد

- User: 695 tests, 0 failed, 0 skipped
- Admin: 722 tests, 0 failed, 0 skipped
- `MixedRouteAuditTest.gpsPointAtAemmeAtharStartsWithBusBeforeMetroToAzadegan` سبز
- `replayRecordedRides`، `replayOneRide` و `the_recorded_bus_leg_is_announced_by_gps` در این اجرا Skip نشدند؛ داده محلی موجود بود و به بیرون فرستاده نشد

## Lint

- User: 0 errors, 195 warnings, 7 hints
- Admin: 0 errors, 137 warnings, 7 hints
- هشدار «Condition is always true» برای LiveScreen دیگر در گزارش Lint نیست

## ساخت

- assemble Debug هر دو نسخه، AndroidTest هر دو نسخه، Release بدون امضا: موفق
- `JournalDatabase_Impl` در mapping هر دو Release حاضر است
- Release روی گوشی نصب نشد

## امولاتور آزمایشی MetroMax_API36

- CityPinsTest با disposable=true: OK
- LiveFollowCameraTest: OK
- LiveFollowTest: OK
- LiveSearchTest: OK
- MapControlBoundsTest: OK
- LanguageScreenTest: OK
- LanguageCoverTest: OK
- AppNameLocaleTest: OK
- LayoutAudit فارسی: OK، serious=33
- LayoutAudit انگلیسی: OK، serious=11
- AppNameResourcesTest آزمون JVM است و جدا سبز ماند

نمودار سفر با ۴۰ سفر مصنوعی روی امولاتور رسم شد. «چهارشنبه» در قلم ۱٫۳ خوانا است. CLIP گزارش‌شده برای برچسب چرخیده False Positive است.

Golden اجرا یا تغییر داده نشد.
