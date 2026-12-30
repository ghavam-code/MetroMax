# مسافر ۱۶۹
PASSED. فایل ثابت dist/MetroMax-1.1.165.apk با SHA-256 زیر و گواهی Release یکسان با ۱۶۸ تأیید شد.

`013B95F9949B79FE996BEF34C037BC5C59B8BB598EC7715F845F40A989479F6C`

شناسه ir.metromax، کد ۱۶۹ و نسخهٔ 1.1.165 با aapt تأیید شد. debuggable در مانیفست فعال نیست. allowBackup خاموش است. R8 و کوچک‌سازی منابع فعال‌اند. حجم ۲۸٬۲۰۰٬۸۹۹ بایت، تغییر صفر و حجم خام DEX برابر ۵٬۴۳۷٬۹۳۶ بایت بود. فهرست مجوزها نسبت به ۱۶۸ تغییر نداشت.
در tools/apk_size.py با Mapping همان User Release، مسیر مرجع خام، نشانگرهای مدیریت در DEX، کلاس‌های اختصاصی انتخاب‌شده و RecordingProvider پیدا نشدند. شمار منابع با پیشوندهای survey، admin_، recording و export_ صفر بود. شش مؤلفهٔ exported شامل MainActivity، دو ورودی Launcher، SystemJobService، DiagnosticsReceiver و ProfileInstallReceiver بود. FileProvider عمومی برنامه محدود به محل بازخورد، به‌روزرسانی و اشتراک است. بررسی مبتنی بر نشانگرها اثبات نبود هر دادهٔ حساس در تمام زمان‌ها نیست.