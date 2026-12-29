PASSED — TokenRetainTest 5 per edition. Online test account and reauthentication not yet verified.
PASSED — MetroAudit161B offline fixture both editions verified on 165 then immediately after install -r 166. Guest rejection did not replace synthetic member account.
First adb reboot hung. Cold-started AVD retained test runners but target packages missing. Reinstalling the same Debug 166 APKs with -r restored access to synthetic credentials in both editions. Not a clean reboot pass.
After adb sync and a second cold AVD boot both packages remained installed. Verification passed on retry after first instrumentation failure under host load. No reinstall on this second boot.
Release 165 fresh in MetroOnline166 blocked at device integrity before login. No emulator security bypass. New Debug baseline built separately from 083866d for follow-up.
MetroAccount166, fresh isolated online Debug 165 both packages installed. Passenger at sign-in. Credentials must not enter shell arguments or logs.
## اصلاح ناسازگاری نشست پس از ورود

- پیش از اصلاح روی شبیه‌ساز ۱۶۵، شناسه محلی عضو بود اما هر دو پرچم تأیید پروفایل صفر بودند. استعلام فقط‌خواندنی نشان داد همان حساب فعال و احراز هویت شده است. در این حالت سرور پیش از بررسی دوباره رمز پاسخ session می‌دهد.
- در SyncWorker بازیابی اطلاعات سرور از مسیر ویرایش دستی می‌گذشت و تغییر فیلدهای خالی به مقدار واقعی، تأیید را پاک می‌کرد. ProfileRepository.restore اکنون سطح پاسخ سرور را برای همان نشست جاری اعمال می‌کند. مسیر دستی همچنان تأیید را در تغییر شماره و کد لغو می‌کند. پاسخ session فقط همگام‌سازی می‌خواهد.
- PASSED در هر ویرایش ۲۳ آزمون مربوط به پروفایل و نشست. نصب هر دو Debug اصلاح‌شده روی Honor با تطابق هش و حفظ زمان نصب. روی شبیه‌ساز ارتقای مسافر ۱۶۵ به ۱۶۶ انجام شد. شروع اولیه از مهلت ADB بیشتر شد. پس از دو همگام‌سازی موفق، هر دو پرچم بدون ثبت مجدد رمز به یک برگشتند.
- در شروع این بررسی گوشی از قبل مهمان بود. این مشاهده به تنهایی اثبات ابطال نشست نیست. Release و Lint قبلی پیش از اصلاح پروفایل هستند.
- PASSED — آزمون واقعی تک‌دستگاهی نسخه مسافر Debug ۱۶۶. پس از ورود مالک روی Honor و راه‌اندازی دوباره شبیه‌ساز، پیش از باز کردن برنامه، حساب ذخیره‌شده روی هر دو دستگاه یکسان و هر دو نشان تأیید فعال بودند. پس از اجرای سرد آنلاین، یک رخداد پایان نشست از سرور ثبت شد. شبیه‌ساز به مهمان برگشت و گوشی تأییدشده ماند. اجرای سرد دوم نیز همین وضعیت را حفظ کرد. این آزمون، ابطال در اولین بررسی آنلاین را نشان می‌دهد. خروج آنی دستگاه آفلاین آزمایش نشد.
