# تغییرات این ادامه نسبت به `beec941`

نسخه عوض نشد. Commit نشد.

## محصول

- مبدأ جغرافیایی: ایستگاه سوار شدن از برنامه، بدون ثبت حضور
- `BrtTracker`: پیاده‌روی، بازیابی پس از قطع GPS، علامت دستی
- راهنمای سوار شدن یک‌بار برای هر نمونهٔ سفر
- جهت و قطعات صوت قابل ترکیب
- اعلان نزدیک شدن فقط برای مقصد و تعویض
- FollowFix با ساعت یکنواخت و رد مختصات نامعتبر
- پین شهری هنگام `update`
- کارت تعویض: پیاده شدن در ایستگاه قبلی، سپس پیاده تا ایستگاه بعدی
- LayoutAudit زبان را در DataStore می‌نویسد
- density در کش نام
- رسم Path خطوط
- لایهٔ Offscreen با تغییر محتوای نقشه باطل می‌شود
- شرط زائد LiveScreen

## آزمون

MixedRouteAudit، WalkToBus، HospitalRouteReplay، BoardingGuide، FollowFix، NearNotice، VoiceClips، JourneyTransfer، CityPins، LiveFollow، LiveFollowCamera، LayoutAudit.

Golden، seed، اکسل مالک، مختصات و جدول حرکت عوض نشد.
