# پرامپت آمادهٔ Codex (دو مرحله: اول پلن، بعد اجرا)

> **الگوی تاریخی** · آخرین تغییر پیش از سامان‌دهی 2026-11-29 · [نمایهٔ مستندات](DOCUMENTATION_INDEX.md)
> نمونهٔ درخواست است. قواعد AGENTS و دستور مالک بر آن مقدم‌اند.

قواعد کدنویسی، پروتکل کار و قالب گزارش در `AGENTS.md` ریشهٔ پروژه است و Codex آن را **خودکار** می‌خواند؛ پس در هر درخواست فقط
«کار» را بنویسید و یکی از دو قالب زیر را بدهید. مدل: `gpt-6.1-sol`، تلاش: `high`.

## مرحله ۱ — فقط پلن (هیچ فایلی تغییر نمی‌کند)

```
codex exec -s read-only -m gpt-6.1-sol -c model_reasoning_effort=high -C D:/ALL_Code/26_Mobile_APP_Metro - < prompt.md
```

محتوای `prompt.md` (جاهای `{...}` را پر کنید):

```text
PHASE 1 — PLAN ONLY. Do not edit, create or delete any file.

You are a senior Android/Kotlin + Python engineer working on MetroMax. Read AGENTS.md and CLAUDE.md first; they are binding.

TASK:
{what must be built or changed, in plain words: goal, who uses it, what "done" looks like}

CONTEXT (read these before planning):
{files / folders / docs that matter, e.g. android/app/src/admin/..., tools/publish/admin_access.sql}

CONSTRAINTS:
{anything specific: edition (user/admin), no new dependency, database must stay backward compatible, UI texts in Persian, ...}

Reply with the plan only, following "Working protocol" step 1 of AGENTS.md: restatement of the task; files to touch/add;
design (modules/classes, responsibilities, how to extend it later, existing helpers reused); impact on data/DB/security/
performance; tests to write and commands to run; risks and open questions; what you will NOT do.
Be concrete (names of classes and functions, not vague phrases). End with the line: WAITING FOR APPROVAL
```

## مرحله ۲ — بعد از تأیید Claude: اجرا، تست، دیباگ، گزارش

```
codex exec resume --last -s workspace-write -m gpt-6.1-sol -c model_reasoning_effort=high -o C:/path/report.md - < approve.md
```

محتوای `approve.md`:

```text
APPROVED.
{Optional: the reviewer's changes to the plan, one per line. These override your plan.}

Now do the whole job without asking again:
1. Implement exactly the approved plan, as a senior engineer would: modular, extensible, no duplication, KDoc on every
   non-trivial class/function, constants named, errors handled.
2. Write the unit tests for all new logic.
3. Compile and run the tests (commands in AGENTS.md step 4). If a check fails, find the root cause, fix it, run it again,
   and repeat. Do not weaken or delete tests. Stop after 3 failed attempts at the same error and report it.
4. Re-read your own diff once as a reviewer would and fix what you find (naming, leftovers, unused strings/imports).
5. Do not commit. Do not touch data/ or database-connection.txt.
6. Finish with the full Persian report under the 8 headings required by AGENTS.md (summary, files, design, tests with real
   command results, problems met and how they were fixed, not-done/unverified, risks, how to check manually).
```

## روند کار (Claude)

1. پلن را می‌خوانم؛ اگر ایراد داشت، با `codex exec resume --last` (باز هم `read-only`) اصلاح می‌خواهم تا درست شود.
2. وقتی پلن خوب بود، `APPROVED` را با اصلاحیه‌ها می‌فرستم.
3. بعد از پایان، دیف را می‌خوانم، بیلد/تست/lint کامل Gradle را خودم اجرا می‌کنم (جعبهٔ Codex معمولاً کش Gradle را نمی‌بیند)،
   روی گوشی می‌بینم، و در صورت ایراد با `resume --last` برمی‌گردانم.

## نکته‌ها

- شل Codex روی این کامپیوتر PowerShell است (بدون `&&`).
- مسیر فایل خروجی `-o` را به شکل ویندوزی `C:/...` بدهید (نه `/c/...`).
- Codex نمی‌تواند پایگاه داده را عوض کند مگر صراحتاً بخواهید؛ فایل‌های SQL را می‌نویسد و اجرایشان با Claude است.
- حساب مدیر، رمز دیتابیس و `data/` هرگز در پرامپت یا خروجی نیایند.
