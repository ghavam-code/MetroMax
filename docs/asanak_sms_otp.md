---
name: "Asanak SMS OTP"
overview: "آداپتور واقعی `deliver_sms` را به وب‌سرویس قالب آسانک وصل می‌کنیم: اسرار در Vault، قالب OTP در پنل، و نصب روی سوپابیس بدون تغییر کلاینت اندروید."
todos:
  - id: "panel-template"
    content: "ساخت قالب OTP در پنل آسانک و ثبت template_id در asanak.txt"
    status: completed
  - id: "vault-secrets"
    content: "نوشتن install_asanak_secrets.py و نصب اسرار در Vault"
    status: completed
  - id: "deliver-sms-sql"
    content: "پیاده‌سازی deliver_sms_asanak.sql و اتصال به apply_schema_v2 --login-v3"
    status: completed
  - id: "probe-docs"
    content: "probe_asanak.py + به‌روز کردن LOGIN_V3.md و اعمال/پروب روی سوپابیس"
    status: in_progress
isProject: false
---

# پیاده‌سازی ارسال OTP با آسانک

> **طرح و پیگیری تاریخی** · آخرین تغییر پیش از سامان‌دهی 2026-12-16 · [نمایهٔ مستندات](DOCUMENTATION_INDEX.md)
> تکمیل کار پنل یا کد به معنی تحویل پیامک نیست. اصلاح اتصال طبق AGENTS به تعویق افتاده است. [وضعیت ورود](LOGIN_V3.md)

## وضعیت فعلی
- ورود مسافر از قبل `metromax_private.issue_code` → `deliver_sms(mobile, pin)` را صدا می‌زند ([otp_daily.sql](../tools/publish/otp_daily.sql)).
- `deliver_sms` فعلاً همیشه `false` است تا تأمین‌کننده وصل شود ([login_v3.sql](../tools/publish/login_v3.sql) خطوط ۲۵–۳۰).
- وب‌سرویس پنل ساخته شده: `metromax_ws` / رمز در `asanak.txt` (خارج از گیت). Base URL مستند ارسال: `https://sms.asanak.ir/webservice/v2rest/template`.
- اندروید تغییری لازم ندارد؛ فقط سرور.

```mermaid
sequenceDiagram
  participant App
  participant LoginFlow
  participant IssueCode
  participant DeliverSms
  participant Asanak
  App->>LoginFlow: login_flow بدون کد
  LoginFlow->>IssueCode: pin شش‌رقمی
  IssueCode->>DeliverSms: mobile و pin
  DeliverSms->>Asanak: POST template
  Asanak-->>DeliverSms: meta.status 200
  DeliverSms-->>IssueCode: true
  IssueCode-->>App: ok ارسال شد
```

## کار در پنل آسانک (قبل از تست واقعی)
1. در «قالب‌ها» / پیامک خدماتی یک قالب OTP بسازیم، مثلاً: `کد ورود مترومکس: {{code}}` (یک پارامتر به نام `code`).
2. `template_id` را در `asanak.txt` بنویسیم.
3. توجه: حساب الان «احراز هویت تایید نشده» است و قالب معمولاً باید تأیید آسانک شود؛ تا آن زمان کد سرور آماده است ولی ارسال واقعی ممکن است رد شود.

## تغییرات کد

### 1) نصب اسرار — فایل جدید `tools/publish/install_asanak_secrets.py`
الگوی [install_kyc_secrets.py](../tools/publish/install_kyc_secrets.py):
- از `asanak.txt` بخواند: `username`، `password`، `template_id`
- در Vault بنویسد/به‌روز کند: `asanak_username`، `asanak_password`، `asanak_template_id`
- بدون چاپ مقدار اسرار؛ فقط dry-run / `--yes`

### 2) آداپتور SQL — فایل جدید `tools/publish/deliver_sms_asanak.sql`
`CREATE OR REPLACE FUNCTION metromax_private.deliver_sms(mobile text, code text)`:
- اسرار را با `public.kyc_secret(...)` بخواند؛ اگر نباشد → `false`
- موبایل را به شکل `09…` نگه دارد
- مثل شاهکار با `extensions.http` یک POST JSON بزند به  
  `https://sms.asanak.ir/webservice/v2rest/template`  
  با بدنه: `username`, `password`, `template_id` (عدد), `destination`, `parameters` = `{"code": <pin>}`, `send_to_blacklist` = 0
- فقط وقتی `status` HTTP و `meta.status` هر دو ۲۰۰ باشند `true` برگرداند؛ در خطای شبکه/`others` → `false`
- هیچ لاگ از کد، رمز یا بدنه ننویسد
- `REVOKE` برای `public`/`anon`/`authenticated` مثل بقیهٔ توابع خصوصی

### 3) اتصال به نصب اسکیما — [apply_schema_v2.py](../tools/publish/apply_schema_v2.py)
بعد از فایل‌های `--login-v3`، `deliver_sms_asanak.sql` را هم در همان تراکنش اعمال کند تا استاب اولیه جایگزین شود.

### 4) پروب — `tools/publish/probe_asanak.py`
با `with_password.py`: استعلام اعتبار یا لیست قالب‌ها از آسانک از داخل دیتابیس (بدون ارسال کد واقعی و بدون چاپ اسرار)؛ برای تأیید اتصال و قالب.

### 5) مستند — [docs/LOGIN_V3.md](LOGIN_V3.md)
جایگزینی جملهٔ «آداپتور همیشه شکست» با آسانک، نام اسرار Vault، و نیاز به تأیید قالب.

### 6) آزمون
- `tools/tests/login_v3.mjs` بدون تغییر منطق (همان override آزمایشی `deliver_sms`).
- پس از تأیید تو:  
  `python tools/publish/with_password.py install_asanak_secrets.py --yes`  
  سپس اعمال `deliver_sms_asanak.sql` (یا `apply_schema_v2.py --login-v3` در صورت نیاز) و یک پروب.

## ریسک‌ها
- بدون `template_id` تأییدشده ارسال واقعی شکست می‌خورد؛ تابع درست `false`/`unavailable` می‌دهد.
- احراز هویت ناقص پنل آسانک ممکن است ارسال را مسدود کند.
- اسرار فقط در Vault و `asanak.txt`؛ هرگز در APK یا گیت.
