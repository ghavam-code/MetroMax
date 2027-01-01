# نتایج اجرای مستقل

| وضعیت | سنجش | نتیجه |
|---|---|---|
| PASSED | Python سایت | ۲۰ آزمون در محیط محلی |
| PASSED | JVM استاندارد | XML مسافر ۷۷۴ و مدیریت ۸۰۲، شکست، خطا و skipped هر سه صفر. بازگشت زودهنگام نظیر MixedReplayTest.kt:۱۹ اثبات بازپخش میدانی نیست. |
| PASSED | Lint دو Debug | صفر خطا، مسافر ۲۱۰ و مدیریت ۱۵۲ هشدار و هر یک ۸ پیشنهاد |
| FAILED | compileUserDebugAndroidTestKotlin | LocalCompanionPhoneTest.kt:۴۹ و ۷۴. اجرای تجمیعی Gradle با --continue فقط به همین دلیل شکست خورد. |
| PASSED | Debug با Firebase پیش‌فرض | مسافر ۵۷۶۰۱۶۵۵ و مدیریت ۵۷۸۶۳۴۹۶ بایت، نصب با install_android.py و تأیید جداگانه هر دو در dumpsys |
| PASSED | User Release استاندارد | ساخت فقط با --release --edition user --build-only، R8 و lintVital، بسته امضاشده ir.metromax نسخه 1.1.173 کد 177 طبق aapt. حجم ۲۸۲۵۸۲۴۳ بایت. در برابر فایل محلی ۱٫۱٫۱۷۰ افزایش ۳۲۷۶۸ بایت، حدود ۰٫۱۲ درصد. همسانی زنجیره ساخت قدیمی قطعی نیست. مقایسه با رقم بدون Firebase قبلی معتبر نیست. |
| PASSED | apk_size.py با نگاشت همان ساخت | reference_paths، dex_markers و mapping_classes خالی، recording_provider غیرفعال |
| PASSED | شبکه کنترل‌شده | ۷۲ حالت exchange، ۴۰ فراخوانی هم‌زمان و مرز زمانی. شکست جداگانه پاسخ دیررس در OPEN_ISSUES |
| BLOCKED | دو دستگاه مستقل | فقط یک Honor موجود بود. avdmanager پیام null داد و محیط اجرای جایگزین را رد کرد. |
| NOT RUN | سایر محیط‌ها | نصب Release، ساخت Admin Release، آزمون رابط مدیریت با instrumentation، Android ۱۲، ۱۳، ۱۵ و ۱۶ واقعی، سفر میدانی و اندازه‌گیری بلندمدت منابع |

دو Release نصب‌شدهٔ مالک قبل و بعد در نسخهٔ ۱٫۱٫۱۷۰ / ۱۷۴ باقی ماندند. Debugها پیش از این آزمون روی گوشی نصب نبودند. فایل‌های خصوصی، اطلاعات حساب و خروجی حجیم در گزارش‌ها نیامده‌اند.

## نتایج نهایی پس از اصلاح ۱٫۱٫۱۷۴ / ۱۷۸

PASSED — JVM مسافر ۷۸۰ و مدیریت ۸۰۸، بدون شکست یا skipped در XML. کامپایل androidTest هر دو موفق شد. در اجرای میانی یک آزمون هنگام تغییر فایل وابسته کامپایل نشد و در اجرای کامل بعدی گذشت. اجرای نخست Lint ناتمام ماند و اجرای مستقل هر دو با BUILD SUCCESSFUL تمام شد.

- lint-results-adminDebug.txt 0 errors, 152 warnings, 8 hints
- lint-results-userDebug.txt 0 errors, 210 warnings, 8 hints

PASSED — ۷۲ سناریوی شبیه‌سازی exchange، تفکیک جهت و نیمه‌شب، پاسخ قدیمی، تغییر آنلاین، بازگشت از خانه. نتایج Honor در CHAT و OPEN_ISSUES ثبت شده است. هر دو Debug با حفظ اطلاعات به ۱۷۸ ارتقا یافتند. نسخه‌های Release روی دستگاه همان ۱٫۱٫۱۷۰ / ۱۷۴ باقی ماندند.

PASSED — dist/MetroMax-1.1.174.apk با Firebase طبق تنظیم عادی، R8 و امضای معتبر طبق apksigner ساخته شد. aapt نام بسته ir.metromax و ساخت ۱۷۸ را تأیید کرد. حجم ۲۸۲۵۸۲۴۳ بایت و اختلاف حجم با ساخت ۱۷۷ صفر است. apk_size.py با نگاشت همین نسخه مسیر داده مرجع خام یا ارائه‌دهنده فایل ثبت مدیریت پیدا نکرد. هیچ انتشار یا بارگذاری نگاشت انجام نشد.
