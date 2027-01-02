# Instructions for Codex (read first)

Read `CLAUDE.md` in full before changing anything: its rules are binding (Persian user text, no commits, version stays 1.1.x,
no endless animations, no main-thread work, no DB password or service key in code, never touch `data/` or `database-connection.txt`).

## Read the tools guide at the start of every task
Read [tools/README.md](tools/README.md) after `CLAUDE.md`. It lists the existing scripts for builds, phone checks,
recording analysis and ride replay. Reuse them before writing new scripts.

Check `tools/` for an existing script before investigating a routine task from scratch. Prefer its documented
workflow and compact summaries to repeated analysis and large logs. Extend an existing tool when appropriate.

### Firebase access and reports
Start in [tools/firebase/](tools/firebase/). Read [README.md](tools/firebase/README.md) and
[CONNECT.md](tools/firebase/CONNECT.md). From the repository root, use `python tools/firebase/connect.py probe`,
then `status` and `crashes` with authorized access. If local authentication is unavailable, use
`tools/firebase/cloudshell_check.py` in an authorized Google Cloud Shell as documented.
Keep credentials and tokens out of chat, logs and Git. Verify Performance traces separately in the console.

For an authorized ride replay, use `python tools/ride_check.py` with the options in the guide.
After a successful run, read `work/ride-replay/<edition>/summary.json` first (`admin` or `user`).
Open `report.html` or `report.md` in the same folder for the timeline. A failed run can leave an older report in place.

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

## Working protocol
1. For a new implementation, inspect the relevant code and give a plan covering scope, files, risks, data impact and verification. End with `WAITING FOR APPROVAL`. Read-only reviews and explicitly requested routine operations can proceed directly.
2. `APPROVED` covers the agreed scope, verification, recoverable fixes and resumption after an interruption. Ask again for material scope changes or irreversible operations that the owner has not authorized. Keep independent work moving when one step is blocked.
3. AGENTS.md governs workflow. CLAUDE.md governs product rules and architecture. The owner's latest explicit correction takes precedence. Keep Room changes compatible with existing installs and include migrations and exported schemas.
4. Push existing commits when requested. Creating a commit, force-pushing and deleting a branch each require specific authorization. Follow the owner's restrictions for local data, credentials and external transfers.

### Mandatory application versioning — Owner decision

- Every new implementation, bug fix, or application change that produces a new deliverable must increment both versionName and versionCode exactly once.
- Increment the patch component of versionName by one.
- Increment versionCode by one.
- Update android/app/build.gradle.kts before producing the new deliverable.
- Keep User and Admin editions on the same application version.
- Inspect the current repository version before incrementing it.
- Never downgrade or overwrite a newer owner-defined version.
- Repeated builds, intermediate fixes, retries, tests, and different variants of the same deliverable must not introduce additional increments.
- Verify the final version in the APK and on the installed device when installation is authorized.
- Include the previous and final version in the completion report.
- Version updates must preserve account sessions, local data, preferences, subscriptions, and upgrade compatibility.
- Do not automatically modify server-side mandatory or optional minimum versions when incrementing the application version.

### Reference data and schema releases (owner decision)

- Use the hybrid release model in [the vault](obsidian-vault/ReferenceSync.md). Data-only edits, additions and deletions use a strictly newer signed network generation. Do not bump the APK for a data-only delivery. Keep the application version rule above for app changes.
- Keep operational data in mm_ops. A direct SQL edit or a base_setting change does not publish a generation. Rebuild and validate the full mobile snapshot, stage it in mm_reference, verify the signature, hash, compatible minimum build and all 16 supplements, then publish the bundle and public.data_version atomically with explicit owner approval. Do not create a second version switch in base_setting. Never advance the pointer alone.
- For incompatible mobile schema changes, ship compatible Room code and exported schemas first. Test upgrades, old clients and offline recovery. Gate the new bundle by compatible build. Do not execute server-supplied DDL on phones. Replace only the encrypted reference database after validation. Retire incompatible old files after successful opening and reader release. Keep a compatible recovery generation and preserve all personal databases, sessions and settings.
- Before live changes restore a fresh archive locally and rehearse the reviewed diff. Follow [the runbook](obsidian-vault/DataRelease.md). Verify the loaded version and digest after process restart. A successful worker alone is insufficient. Correct a bad release with a higher generation.
- Keep the [vault index](obsidian-vault/MetroMax.md) and relevant linked notes current when behavior, tools or owner decisions change. Distinguish tested outcomes from policy and pending work.

## Test, review and install
Only User Release is eligible for public distribution. Admin is private owner tooling. Never include Admin in public release workflows.

- Owner decision (2027-01-01): When testing the Android app, install the signed User Release on the connected physical test phone and run the relevant scenarios on that phone. This is standing authorization for User Release testing. Identify the test phone first, then run `python tools/install_android.py --release --edition user --serial SERIAL`. Preserve existing data with `install -r`, verify the installed version and report actual device results. If the target is ambiguous, ask which phone to use.
- The owner controls `productFlavors` and device security flags. Leave them unchanged and report any build or runtime blocker. Other phone installations require an explicit request. For build-only requests use `--build-only`.
- Debug is intended to send data like Release for testing. Treat its backend as live. Supabase is the intended direct database target. The owner deferred the Asanak integration fix. See [Gradle repository history and rollback](docs/GRADLE_REPOSITORIES.md).
- The owner confirmed the custom domain is still being set up, so HTTP 502 is expected for now. Keep it configured in the app. Direct Supabase fallback works for offline data downloads.
- Review the diff for scope, accidental secrets, migrations and both editions. Run relevant checks and record actual results. On failure, identify the cause and retry with a concrete adjustment. If the same cause persists after three attempts, continue with viable alternatives and report the remaining blocker.
- Python checks from `tools/`: `python -m unittest discover -s tests`.
- Android checks from `android/` on PowerShell: set `$env:JAVA_HOME='D:/DevTools/jdk-17'` and run `.\gradlew.bat --offline --max-workers=1 :app:testUserDebugUnitTest :app:testAdminDebugUnitTest :app:lintUserDebug :app:lintAdminDebug` for shared changes. Diagnose actual Gradle failures. Separate JVM, emulator, physical-device and field results.
- From the repository root, run `python tools/install_android.py` for both Debug editions or `python tools/install_android.py --release` for both signed Release editions. Use `--edition user` or `--edition admin` for one, `--serial SERIAL` for a specific phone, `--build-only` for archives without ADB, and `--check` for Python tests plus both Debug JVM and Lint tasks. These commands run without an AI session. Follow [the build guide](docs/DEVELOPMENT_SETUP.md). Use the configured version when building another variant of the same code. For a new version update versionName and versionCode in android/app/build.gradle.kts first.
- Release signing uses tools/sign_android.ps1 and the owner's Windows DPAPI credentials outside the repo. Never print secrets or use the debug key as a substitute. The script checks signer pins and existing release certificates, archives in dist/, upgrades with adb install -r and verifies package versions. Never uninstall to bypass signature errors. Keep Admin APKs private.
- Use device-specific ADB commands for device checks. Confirm any requested runtime behavior on the target device after installation. Avoid connected Android test tasks on a host with a personal phone attached.

## Reporting
Report in Persian. For substantial work cover summary, changed files, design, verified tests, problems and fixes, unverified items, risks and manual verification. For routine Git, build or install requests, a brief result and any blocker are sufficient. Report installation only after verifying the package and version on the target device.
