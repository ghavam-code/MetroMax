# MetroMax (package `ir.metroyab`) — project guide

Android app (Kotlin + Compose) that finds the Tehran metro station from the cells of both SIMs, plus Python
PC tools that build its data. The owner writes Persian: **every reply to them is in Persian.**

## Rules the owner has set (do not re-ask)
- No commits unless asked. Stay on version 1.1.x; bump `versionCode`/`versionName` in `android/app/build.gradle.kts` for each APK.
- Location switched off: the system's one-tap dialog (play-services-location, `LocationSwitch`); without Google services the settings screen. Never an explanation dialog of ours first.
- Metro tracking is by cells. GPS only: a "near" notice 500 m before ground-level stations, and the BRT dot (≤200 m of a stop). BRT is not tracked.
- User-facing text never mentions antennas/cells or how detection works. No questions to the user while tracking.
- Scan interval fixed at 3 s. The app must stay light: no endless animations (use `Ticker.kt`), no work on the main thread.
- While any access is missing the app opens on Settings; granted rows leave the list (the OEM-background row stays).
- `data/` (recorded rides, master DB) never goes to external tools or services, except the owner's own Supabase (`tools/publish/`).
- Never screenshot the phone unless MetroMax is the top activity. Phone: Honor X7c over adb.
- Two flavors: `dev` («مترو مکس در حال توسعه», id `ir.metroyab.dev`, survey + admin, `DATA_COLLECTION`) and `publish` («مترومکس», neither). Build `assembleDevBenchmark` / `assemblePublishBenchmark`.
- Online DB = Supabase (readable names: `docs/ONLINE_DATABASE.md`, `tools/publish/schema_map.py`). The APK holds only the publishable key; RLS: metro tables read-only, `phone_uploads` insert-only. The DB password lives only in `database-connection.txt` (gitignored). The dev app uploads finished rides via WorkManager (`online/UploadWorker`) then deletes them. `ACCOUNT_API_URL`/`UPDATE_MANIFEST_URL` still blank.
- Positions are never invented: a station without a real source stays without one.

## Build, test, install (Git Bash)
```bash
export JAVA_HOME=/d/DevTools/jdk-17
cd android
./gradlew.bat --offline :app:testDebugUnitTest :app:lintDebug :app:assembleBenchmark   # ~5-9 min
cp app/build/outputs/apk/benchmark/app-benchmark.apk ../dist/MetroMax-<version>.apk
MSYS_NO_PATHCONV=1 /d/DevTools/Android/sdk/platform-tools/adb.exe install -r "D:\ALL_Code\26_Mobile_APP_Metro\dist\MetroMax-<version>.apk"
```
- `benchmark` = release (R8) signed with this PC's debug key. `SIGNER_SHA256` in `build.gradle.kts` pins that key:
  an APK signed elsewhere shows "not genuine". `expiresOn` there is the version's expiry (build fails if past).
- Python tools: `cd tools && PYTHONIOENCODING=utf-8 python -m metro_tools <command>`; tests: `python -m unittest discover -s tests`.
- Data pipeline: `pull` (phone exports) → `update` (= load-seed, import, label, promote, export-app). After any seed change
  check the timetable is still **59 patterns**. `repair-brt` fixes BRT positions/order. Back up `data/metro_master.db` first
  (`D:\ALL_Code\_backups_26_Metro`).
- Replay a ride: `ReplayTest` (all rides in `data/processed`, must report 0 wrong arrivals) and `RideReplayTest`
  (one export file with its trip: `-Dmetroyab.ride=<file.json>`; report in `android/app/build/reports/ride.txt`).

## Pitfalls already paid for
- Long heredocs break in Git Bash ("unexpected EOF"): write scripts with the Write tool, then run them.
- Python on this PC prints cp1252: set `PYTHONIOENCODING=utf-8`.
- Scripted edits: assert each replacement matched exactly once; never `rm` sources in the same `&&` chain as a risky step.
- Room reference DB: bump `version` in `ReferenceDatabase.kt` when columns change, compile (writes the schema json), then `export-app`.
- Windows temp-file locks can fail one Python test at cleanup; a real failure names an assertion.
- Scripted edits tend to leave fully-qualified names in code: `python tools/inline_names.py --apply` turns them into imports (then compile).

## Where things are (`android/app/src/main/java/ir/metroyab/`)
| Folder | What |
| --- | --- |
| `engine/` | Pure Kotlin: `TrackingEngine` (scan in → estimate + events), `BeliefTracker`, `CellKnowledge`/`EvidenceBuilder`, `TripTracker`, `RouteGuards` (wrong platform, overdue), `EngineConfig` (all knobs) |
| `tracking/alarm/` | Every alarm (destination, line change, wrong way): `AlarmSpec`/`AlarmSpecs` decide, `AlarmSession` follows (pure), `DestinationAlarm` plays, `AlarmAnswers` answers. Scenarios: `docs/proposals/alarm-scenarios.md` |
| `tracking/` | The foreground service and its helpers: `TrackingService` (loop), `ScanJournal` (per-scan record/problems), `RideEvents`, `RideCommands`, `GpsPolicy`, `SurfaceWatch`, `TransferReminder`, `RingWatch`, `BrtWatch`; `contract/` = state shared with the UI |
| `notify/` | Alarm, arrival/near/reminder notices, warnings, overlay banner, volume; every message is built by `Notifications.builder`/`post` |
| `data/` | Room: `reference` (shipped metro DB, v10), `journal` (rides), `shops`; `settings` DataStore |
| `planner/`, `schedule/` | Route planning (walk + BRT + metro), official timetable and train matching |
| `profile/`, `missions/`, `inbox/`, `kyc/`, `chat/`, `quiz/`, `wallet/` | People features; `AccessPolicy.kt` (`Feature` enum) is the single source of who may do what |
| `util/Access.kt` | The accesses the app asks for, defined once (settings list, ask-when-needed dialogs and the open-on-settings rule read it) |
| `update/` | In-app update (manifest, checksum, installer) and `Integrity` (signer pin) |
| `ui/` | Compose screens by section; `ui/map/` the map; `ui/components/` shared pieces |
| `res/values/` | `strings.xml` (shared) + `strings_ride`, `_settings`, `_people`, `_commerce` |

`tools/metro_tools/`: `seed` (load-seed also fits each hop's drawn course to its stations: `course.py`), `intake`, `labeling`, `promote`, `app_export`, `timetable`/`official`, `schematic`,
`brt/` (package: common, fetch, parse, guide, seedio, layout, official; `brt.X` still works) and `brt_repair`; hand data in `data/seed/` (`station_status.csv`,
`line_status.csv`, `service_overrides.csv`, `station_names.csv` (names OSM spells differently), `underground_platforms.csv` (a line's platform underground at an otherwise surface station), `karaj/`, `brt/guide_order.csv`).

## Promo website
- `website/site/` is the static introduction site (upload its contents to object storage; see `website/site/README.txt`). `website/tools/gen_map.py` rebuilds its map from `data/seed`; `website/tools/cdp.py` takes real-browser screenshots. Excluded from graphify. Text rules: no mention of antennas/cells/internet/SIMs, no invented numbers, server features marked "به‌زودی".

## Docs
- History: `docs/PROJECT_HISTORY.md` is an index; read only the period file you need in `docs/history/`. New entries go to the end of
  `06-v1.1.9-onward.md` plus one line in the index.
- `docs/proposals/` (roles graph, identity API, signal methods), `docs/RELEASE_HARDENING.md`.
- `graphify-out/GRAPH_REPORT.md`: code graph (`graphify update .` after code changes).
