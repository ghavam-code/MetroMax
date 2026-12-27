# نتایج آزمون

شرایط: ویندوز، Gradle آفلاین، گوشی Honor ALT-LX2 سریال `A9SSBB4B12109658`.
نسخه نصب‌شده: Debug مسافر و مدیریت `1.1.157` / `162` با `install -r`.

## قبول

| آزمون | نتیجه |
| --- | --- |
| Python از `tools/` | ۱۲۸ آزمون، OK |
| GuideDataTest / GuideEnglishTest | قبول، User و Admin |
| TransferDirectionTest | ۴ آزمون، صفر شکست |
| LegacyBrtMigrationTest | ۳ آزمون، صفر شکست |
| PlatformWalksTest / DirectionalRoutingTest | در JVM کامل قبول |
| JVM User | ۷۱۷ آزمون، ۰ شکست، ۰ ردشده |
| JVM Admin | ۷۴۴ آزمون، ۰ شکست، ۰ ردشده |
| Lint User | ۰ خطا، ۱۹۵ هشدار، ۷ نکته |
| Lint Admin | ۰ خطا، ۱۳۷ هشدار، ۷ نکته |
| assemble Debug User/Admin | موفق |
| assemble AndroidTest User/Admin | موفق |
| git diff --check | بدون خطای فاصله؛ فقط هشدار CRLF |
| previewLeaveDoesNotCancelALiveAlarm | قبول |
| liveAlarmWinsOverPreview | قبول |
| destinationStopClearsRinging / doubleStop / newAlarmAfterPreviousStop | قبول |
| holdUntilControllerStopAlarm + dumpsys | ویبره سخت‌افزاری قطع شد و تا ۳۰ ثانیه برنگشت |
| holdUntilServiceStopAlarm + dumpsys | همان شاهد سخت‌افزاری |
| stopAlarmActionReachesTheService | پس از اصلاح شاهد، قبول؛ `mCurrentVibration=null` |

خط پایه قبلی: Python ۱۱۴، JVM User ۷۰۸، Admin ۷۳۵. آزمون حذف یا ضعیف نشد.

## شکست اولیه که اصلاح شد

- `stopAlarmActionReachesTheService` ابتدا شکست خورد چون `isRinging` نمونه محلی آزمون را می‌سنجید، در حالی که سرویس نمونه خودش را متوقف می‌کند. شاهد به مالک مشترک ویبره تغییر کرد و آزمون دوباره قبول شد.

## Failed

- هیچ آزمون نهایی Failed نماند.

## Skipped

- هیچ آزمون اجراشده Skip نشد.

## Not Run / Blocked

- قلم سیستم ۱٫۳: Not Run (تنظیمات گوشی مالک عوض نشد).
- حالت آفلاین / قطع شبکه: Not Run.
- تعویض شهر روی گوشی: Not Run؛ متن تأیید خود برنامه می‌گوید پین‌ها پاک می‌شوند.
- تأیید آلارم روی صفحه قفل: Not Run.
- رابط نسخه مدیریت روی گوشی: Not Run (فقط نصب شد).
- سفر واقعی و شروع سفر: Not Run (بدون اجازه).
- Golden Image نقشه: خارج از محدوده.
- بنچمارک طولانی ۳۰ ثانیه‌ای قبلی: اجرا نشد؛ فقط یک نمونه کوتاه pan گرفته شد.
