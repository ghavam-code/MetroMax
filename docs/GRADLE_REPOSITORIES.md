# مخازن Gradle مترومکس و روش بازگشت

> **مرجع فنی** · آخرین تغییر پیش از سامان‌دهی 2026-12-16 · [نمایهٔ مستندات](DOCUMENTATION_INDEX.md)
> ترتیب مخازن و بازگشت از تغییر وابستگی‌ها

در ۲۰۲۶/۱۲/۱۶ مالک پروژه ترتیب جدید مخازن را تأیید کرد. مبنای مقایسه، فایل [تنظیمات Gradle](../android/settings.gradle.kts) در کامیت `6133acb` است. طبق توضیح داخل فایل، دریافت افزونهٔ اندروید از مسیر Google در شبکهٔ زمان تغییر با خطای ۴۰۴ روبه‌رو شده بود.

## ترتیب جست‌وجو از اولین تا آخرین مخزن

| بخش | قبل از تغییر | ترتیب تأییدشده |
|---|---|---|
| افزونه‌ها، `pluginManagement` | Google، Maven Central، Gradle Plugin Portal | local-maven، Maven Central، Gradle Plugin Portal، آینه‌های Aliyun به ترتیب google و central و gradle-plugin، سپس Google |
| کتابخانه‌ها، `dependencyResolutionManagement` | Google، Maven Central | local-maven، Maven Central، آینه‌های Aliyun به ترتیب google و central و public، سپس Google |

فیلتر گروه‌های Google برای افزونه‌ها و سیاست `FAIL_ON_PROJECT_REPOS` حفظ شده‌اند. آدرس پایهٔ آینه‌ها `https://maven.aliyun.com/repository/` است. اولویت مخزن محلی یعنی نسخه‌ای که در آن موجود است می‌تواند پیش از مخازن اینترنتی انتخاب شود.

## فایل‌های اضافه‌شده

> **در مخزن فعلی** · در `36c1ecd` هر پنج مسیر زیر در خروجی `git ls-files android/local-maven` هستند. توضیح بعدی مربوط به بررسی اولیه است. وجود این پنج فایل به‌تنهایی کامل بودن کش آفلاین را تضمین نمی‌کند.

هنگام بررسی، پنج فایل زیر در `android/local-maven/` هنوز در Git ثبت نشده بودند. بنابراین وجود آن‌ها در یک کپی تازه از مخزن تضمین نمی‌شود.

```text
com/android/application/com.android.application.gradle.plugin/9.2.1/com.android.application.gradle.plugin-9.2.1.pom
com/google/devtools/ksp/com.google.devtools.ksp.gradle.plugin/2.3.13/com.google.devtools.ksp.gradle.plugin-2.3.13.pom
com/google/devtools/ksp/com.google.devtools.ksp.gradle.plugin/maven-metadata.xml
com/google/devtools/ksp/symbol-processing-gradle-plugin/2.3.13/symbol-processing-gradle-plugin-2.3.13.jar
com/google/devtools/ksp/symbol-processing-gradle-plugin/2.3.13/symbol-processing-gradle-plugin-2.3.13.pom
```

## بازگشت در صورت نیاز

۱. از ریشهٔ پروژه در PowerShell اختلاف را بررسی کنید و یک نسخهٔ پشتیبان از تنظیمات فعلی بگیرید.

```powershell
git diff 6133acb -- android/settings.gradle.kts
$backup = Join-Path $env:TEMP ("metromax-settings-" + [guid]::NewGuid() + ".gradle.kts")
Copy-Item -LiteralPath android/settings.gradle.kts -Destination $backup
Write-Output $backup
```

۲. در هر دو بخش فقط سطرهای `local-maven` و Aliyun و توضیح مربوط به آینه را بردارید. بلوک Google را با حفظ فیلترهایش به ابتدای هر فهرست برگردانید. ستون «قبل از تغییر» ترتیب دقیق را نشان می‌دهد. تغییرات بعدی فایل را حفظ کنید. نیازی به پاک کردن پوشهٔ محلی، فایل‌های Room یا کش Gradle نیست.

۳. ساخت هر دو نسخهٔ دیباگ را بدون نصب روی گوشی بررسی کنید. دستور زیر برای بررسی دسترسی به مخازن اصلی به اینترنت نیاز دارد.

```powershell
$env:JAVA_HOME = 'D:/DevTools/jdk-17'
Push-Location android
try {
    .\gradlew.bat --refresh-dependencies --max-workers=1 :app:assembleUserDebug :app:assembleAdminDebug
} finally {
    Pop-Location
}
```

۴. اگر دریافت وابستگی‌ها شکست خورد، در همان نشست و از ریشهٔ پروژه با دستور زیر تنظیمات پشتیبان را بازیابی کنید، به شرطی که از زمان پشتیبان‌گیری تغییر دیگری در فایل نداده باشید.

```powershell
Copy-Item -LiteralPath $backup -Destination android/settings.gradle.kts -Force
```
