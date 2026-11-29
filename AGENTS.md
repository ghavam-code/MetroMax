# Instructions for Codex (read first)

Read `CLAUDE.md` in full before changing anything: its rules are binding (Persian user text, no commits, version stays 1.1.x,
no endless animations, no main-thread work, no DB password or service key in code, never touch `data/` or `database-connection.txt`).

## How to write code here (the owner reviews it as Claude's handwriting; Claude approves or rejects your diff)
- Small, plain Kotlin. One job per file/class; pure logic (no Android types) in its own class so a JVM unit test can cover it.
- Every non-trivial class and function has a KDoc `/** ... */` saying what it is for and WHY, in one or two sentences. No noise comments.
- Names say what a thing is. No abstractions "for later": add an interface only where two implementations exist today.
- Constants in a `companion object` (`private const val`), never magic numbers inline.
- A stateless group of helper functions is a plain `object` (or top-level functions, `@Composable` ones too), NEVER a class with a private constructor plus a companion object. Constants of such an object/file are `private const val` in it.
- Anything that sets a `loading` flag resets it in a `finally` so a cancelled job (the user left the screen) cannot leave the screen stuck on loading.
- User-facing text only in `res/values/strings*.xml` (Persian). Strings for one feature stay together in the matching `strings_<area>.xml`; keys are `<area>_<what>` (`wallet_pay`, `fb_send`); two keys with the same text in the same area are one key.
- Open a system screen with `Context.openSafely(intent)` (util/ContextExt.kt); keep SharedPreferences/DataStore behind a small class of its own domain (`PermissionOffers`, `FeedbackPhotoQuota`), never inside a screen.
- Follow the neighbouring code's style and the folder map in CLAUDE.md. New code next to the code it belongs with.
- Never invent data or positions. Never swallow errors silently: log with `Log.w`/`Log.e` or surface them to the UI.
- Scripted edits: assert each replacement matched exactly once. Do not delete sources in the same command as a risky step.
- Add or adapt a unit test for every pure-logic change. Keep existing tests green.

## Working protocol (always, in this order)
1. **PLAN first, edit nothing.** Unless the message starts with `APPROVED`, you are in the planning phase: read what you need, then reply with the plan only and finish with the line `WAITING FOR APPROVAL`. The plan lists: your restatement of the task; the files you will touch or add; the design (new modules/classes, what each is responsible for, how it can be extended later, which existing helpers you reuse); impact on data, database schema/migrations, security and performance; the tests you will write and the commands you will run; risks and open questions; what you will NOT do. Claude (the supervisor) approves, changes or rejects it.
2. **Implement only after `APPROVED`.** Do exactly the approved plan; the reviewer's changes to the plan override yours. If the plan turns out to be wrong, stop and say so instead of improvising.
3. **Write like a senior engineer.** Modular and extensible: single responsibility per file/class; pure logic separate from Android/UI/IO; dependencies point one way (ui -> logic -> data); search the project for an existing helper before writing a new one; no duplication, no dead code, no god classes, no speculative abstractions; small functions; explicit error handling and edge cases (empty, null, huge, offline, cancelled); keep Room/DB changes backward compatible (migration + exported schema).
4. **Verify yourself, then debug.** After writing: compile, write unit tests for the new logic and run them. Commands: Python tests `cd tools; python -m unittest discover -s tests`; Android unit tests `Set-Location android; $env:JAVA_HOME='D:/DevTools/jdk-17'; .\gradlew.bat --offline :app:testAdminDebugUnitTest` (your sandbox usually cannot resolve Gradle's offline cache: if it fails for that reason say so, then verify what you can another way, e.g. compile and run the pure-logic tests directly, and state exactly what stayed unverified; Claude runs the full Gradle build). Your shell on this PC is Windows PowerShell 5.1: no `&&`/`||`. When something fails: read the error, find the root cause, make the smallest fix, re-run; repeat. Never weaken, skip or delete a test to make it pass, and never claim success without having run the check. After 3 failed attempts at the same error stop and report it.
5. **End with the full report** (below). Do not commit.

## Reporting
Finish with a report in Persian under exactly these headings:
1. خلاصه (what was done, in 3-5 lines)
2. فایل‌ها (every changed/new/deleted file: path - what and why)
3. طراحی (modules/classes, responsibilities, how to extend it later)
4. آزمون‌ها (tests added; every command you ran with its real result, passed/failed counts)
5. مشکلات و رفع آن‌ها (every problem met while building/debugging and how it was solved; write "مشکلی پیش نیامد" only if true)
6. انجام‌نشده یا تأییدنشده (what you could not run or check, doubts, shortcuts, anything you skipped)
7. ریسک‌ها و کارهای بعدی
8. روش بررسی دستی (how Claude/the owner can check it on the phone or database)
Never write that something works unless a command you ran showed it. Do not commit. Do not stop after reading or planning in the implementation phase: edit the files.
