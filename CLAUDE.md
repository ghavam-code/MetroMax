# MetroMax (package `ir.metromax`) — project guide

Android app (Kotlin + Compose) that finds the Tehran metro station from the cells of both SIMs, plus Python
PC tools that build its data. The owner writes Persian: **every reply to them is in Persian.**

## Rules the owner has set (do not re-ask)
- No commits unless asked. Stay on version 1.1.x; bump `versionCode`/`versionName` in `android/app/build.gradle.kts` once per new deliverable, never per APK, retry or variant. Follow AGENTS.md Mandatory application versioning.
- Location switched off: the system's one-tap dialog (play-services-location, `LocationSwitch`); without Google services the settings screen. Never an explanation dialog of ours first.
- Metro tracking is by cells; GPS (owner, Nov 2026): at ground-level platforms only, the GPS's opinion is mixed with the
  cells' belief, share 60 % at the platform falling to 40 % at 500 m, the rest the cells' (`engine/SurfaceGps`,
  `EngineConfig.gpsSharePlatform`/`gpsShareReach`; its opinion itself fades steeply with distance, so a train held 300 m
  out is not announced; it adds no witness, so a station only the GPS names waits for the train to stand; the cells'
  stale station it overruled is muted until they move on); underground share 0. Announced at 60 % for 2 scans (STILL
  counts double). For the expected ground-level stop, proximity is silent at 500 m (70%) and warns on the first
  valid fix within 400 m while moving or stopped ("get ready to get off" with the alarm's sound only at the destination
  or a line change, else a plain station notice: `SurfaceWatch.getsOffAt`). Only a stop on the platform confirms a GPS
  arrival. Brief GPS gaps hold a stationary platform (no change at all while held); unexpected arrivals need
  independent confirmation before they change the trip (own cells, or standing on a platform the GPS confirms).
  Surveys record fixes for replay. The BRT dot is shown within 200 m of a stop.
- **Announcements never depend on the timetable** (owner, Dec 2026: trains run late or early, break down, or someone is
  on the track).
- BRT (owner, Dec 2026): a trip to a BRT stop is followed by **GPS alone** (`engine/BrtTracker`), cells play no part; only
  the next planned stop, once the bus has left the current one: 80 % at 400 m rising to 100 % at 300 m, announced then.
  A jammed receiver (`engine/GpsJamFilter`: a jump or a speed over 200 km/h, until 3 plausible fixes) is ignored
  everywhere. **No cell heard on the street is ever kept or labelled** (owner, Dec 2026): a BRT ride's scans are
  recorded without cells, `learned_cell` is emptied, and the PC labeling/promotion skip every station id >= 5001 (marks and GPS alike).
  On a BRT ride a fix worse than 400 m (or refused by the jam filter) shows «GPS با اختلال روبه‌روست…» (`TrackingProblem.GPS_POOR`), silently. No automatic BRT detection without a trip. A mixed way (bus + metro, owner Dec 2026) is followed leg by leg
  (`Trip.legs` from `PlannedWay.tripLegs`, `engine/WayLegs`): each leg is a trip for its own tracker; a middle leg warns nothing
  before its end and its end is a change notice with the alarm's sound (`ArrivalAlerts.onLegEnd`), never the destination alarm;
  on a bus leg the metro engine finding a station of the next metro leg takes over; a mark of a BRT stop on a bus leg goes to
  `BrtTracker.confirmStation`. One start button for a mixed way.
- What the chosen city changes (owner, Dec 2026): only live, trip, station guide, shops and missions. Profile, points,
  medals, my trips, chat and games, feedback and settings are the same for every city: they read `MetroCatalog`
  (`ReferenceRepository.catalog()`, all cities), never `reference`.
- Trip flow (owner, Dec 2026): the pre-alarm resets to one station on every visit; the start button sits under the two
  ends (no question and no hint before a mixed way) and opens the live page; a recent phone fix in the city fills an
  empty origin (`ui/trip/GpsOrigin`, `model/RecentFix`); saved trips (10 per city, 10-letter names,
  `planner/FavouriteTrips`). Live: `ui/live/LiveLayers` - a walk opens the city map, the first station found closes it
  and starts the trains, once a ride, the person's later switches stay.
- Cities (Settings «شهر مترو», `model/City.kt`): Tehran+Karaj, Mashhad, Isfahan, Shiraz, Tabriz; `ReferenceBuilder.forCity`
  cuts the reference data by `line.network`. Positions and courses come from the owner's file (`work/metro-stations-location.csv`
  + `metro-lines-location.geojson`) via `python -m metro_tools import-neshan <csv> <geojson> --write` (Tehran ids never
  change; other cities in `data/seed/cities/<slug>/`, ids 1001+/2001+/3001+/4001+, no cells yet, surface never guessed).
  Each city's map: `model/City.kt` `CityMap` (twin: `tools/metro_tools/cities.py`, `tests/test_cities.py` checks they agree):
  its own plane origin (immutable `model/MapPlane` on the city's `ReferenceData`), street map `basemap-pbf <iran .osm.pbf> --city <slug> --install` (Geofabrik extract, minutes; `work/iran-*.osm.pbf`; `fetch-basemap --city` = Overpass, hours),
  border `fetch-boundaries --city <slug>`, pan box, opening view. Their trains run on an estimated timetable
  (`city_schedule.py` from `data/seed/cities/<slug>/service.csv`: hours/headway with sources, hop times from course length
  at the published end-to-end time or average speed; source `estimate:<slug>`), apart from Tehran's 71 official patterns.
  The Parand branch's course is OSM's (`osm-course tehran-1p 6151834 --write` -> `data/seed/geo_tracks_osm.csv`, laid
  over `geo_tracks.csv` and the cities' tracks by load-seed, so `import-neshan` does not undo it). Straight, missing or
  off-rail (> 50 m) hops of every city: `pbf-courses <iran .osm.pbf> [--write]` (the lines' OSM relations, else the metro
  tracks along the hop; report `work/course_check.md`; hops OSM itself draws straight stay straight).
- Phone calls (owner, Dec 2026): a call usually takes every SIM off 4G. The call is read from the phone state only
  (`tracking/CallWatch`, READ_PHONE_STATE, never the audio mode); `engine/CallDisruption`: in a call with no fresh 4G (cell age
  <= 10 s) for 3 scans -> once per call a silent 10 s notice + short vibration «در حین تماس تلفنی، اعلام ایستگاه‌ها ممکن است با تأخیر باشد…»;
  the overdue warning waits during the call and 60 s after. While disrupted (`CallDisruption.disrupted`) on a metro trip the GPS
  stands in for every station, underground too (`engine/CallGpsFallback`: a stop still ahead on the plan within 400 m of a fix
  <= 150 m, <= 10 s old, once per call -> `TrackingEngine.confirmByGps`, the engine's own arrival, by_user=false; `GpsPolicy`
  keeps the receiver on meanwhile); when the call ends or fresh 4G is back it is forgotten and the old rules apply. A station heard past the destination (the destination between the last
  station and it) rings the destination alarm, not wrong way (`TripTracker`). Coverage per station/operator/RAT: `python tools/coverage_report.py`.
- User-facing text never mentions antennas/cells or how detection works, not even as the reason for an access (owner, Nov 2026). No questions to the user while tracking. Airplane mode is warned about (banner + one notice: GPS loses accuracy); no signal (tunnel) shows nothing (`ScanJournal.problem`).
- Line 5 ends at Golshahr; Golshahr - Mamut - Hashtgerd is the Hashtgerd line `tehran-5g` («5G», #A93A33, routes
  `tehran-5g:golshahr`/`:hashtgerd`, own timetable from the workbook), a branch like Parand's; stations 1/2 are «هشتگرد
  (شهید قاسم سلیمانی)» / «ماموت (شهید فخری زاده)» (`station_names.csv`). Express trains (EXP, line 5, weekdays):
  `tt_pattern.express` (Room v12), drawn as a red forked arrow. Live trains stand 15 s at every stop (published minute +15 s
  arrival, +30 s departure: `schedule/TrainMovement`, drawing only; trips stored past 24:00 run after midnight and a
  terminus with no train left counts down to the next morning's first: `schedule/ServiceDays`); each terminus (every station a direction's trains start from: line 1's Kahrizak and
  Shahr-e Rey, line 4's first-train Azadi until that train left) shows a countdown signpost in its line's colour, off the
  line and pointing the way out (`schedule/TerminalDepartures`, `ui/map/TerminalSign` + `TerminalClockLayer`). Colours:
  1P orange #FF8A00, 4M lemon #C6D52B, 5G #A93A33. The station banner over other apps splits its border between all the station's line colours
  (`notify/SplitBorderDrawable`) and a BRT stop's notice carries «BRT» at its left end. Walks on the map are footprints (`drawFootprints`). Signs and badges write in `ui/theme/lineInk` (dark on light lines);
  per-station sign placements in `CityMap.signPlacements` (each sign takes the first of `TerminalSign.candidates`
  (its own place, then level ones in 8 directions) that covers no name, no other sign and no track); an express next train reads "EXP" in red. Names, trains and signs are drawn at the map's
  scale (`mapScaleFactor`): zooming out shrinks them, never hides them. Unopened stations/lines are not in the data at all
  (Vavan, Karaj 3-6 removed Nov 2026). Live, not tracking: a station search on the board; the phone's own GPS dot
  (`ui/live/rememberPhoneFix`, only while visible).
- Device checks (`security/`, owner Dec 2026): root, debugger and hooking tools, emulator, developer options / USB debugging.
  Each is a `BLOCK_*` BuildConfig switch in the `user` flavor of `build.gradle.kts` (all `true` for passengers;
  `DeviceIntegrity` still applies them only to non-debug builds, so Debug testing is unaffected). The admin edition never
  refuses. Only `MainActivity` refuses (never the tracking service or an alarm). Nothing is read from the phone for a
  switch that is off.
- Logo (owner, Dec 2026): the plain train in the app (`ui/AppMenu.kt` `Logo`); the home-screen icon is plain, or the train with a
  crown and «PRO» while Pro (`profile/ProIcon`, two activity aliases). Selectable logos were tried and dropped. The tour and «درباره ما»
  use the owner's pictures' upper halves without the train (`scene_*`, `python tools/tour_scenes_build.py <work/logo & baner/New folder/MetroMax-WebP-Lower-Layout>`).
  The menu shows the days of Pro left as a bare number between the logo and the Pro badge, nothing once it ends. «درباره ما» ends with «ورود به اپ».
- No low-power setting (owner, Dec 2026): motion stops only with the phone's own "remove animations". Light/dark/automatic is chosen in the menu's header (`ui/ThemeSwitch`), not in Settings.
- Scan interval fixed at 3 s. The app must stay light: no endless animations (use `Ticker.kt`), no work on the main thread.
- Runs on Android 9 (minSdk 28; owner, Dec 2026, for the safer Keystore: was Android 5) to the latest. AndroidX is
  still at the last releases that ran on Android 5 (Compose BOM `2025.11.01` = Compose 1.9, core 1.17, activity 1.10,
  lifecycle 2.9, Room 2.7, DataStore 1.1) plus core library desugaring: they may be upgraded now, as a separate step
  with Gradle online (the offline cache has only these). Guard calls newer than 28 with `Build.VERSION.SDK_INT`;
  system services via `ContextCompat.getSystemService`. An access that does not exist on a version counts as given
  (`Permissions`), or the app would open on Settings forever.
- Every screen fits from the smallest font to 200 % and on 320 dp wide phones: no fixed heights or sizes around text
  (`heightIn(min)`), button rows via `ActionRow`, discs/badges via `TextDisc`/`withFont`, full pages via `CenteredPage`
  (`ui/components/Scaled.kt`), few-option choices via `ChoiceRow` (`Choices.kt`), chips and badge rows in `FlowRow`.
  Names of stations are never cut to one line. Check with the layout audit (below).
- First start: welcome -> city -> each missing access on its own page -> ready (`ui/intro/IntroScreen.kt`, setting `introDone`; skipped on an update when every essential access is already given).
- While any access is missing the app opens on Settings; granted rows leave the list (the OEM-background row stays).
  Exception: only the location switch off -> the home section with the system's one-tap dialog (`AppShell`).
- `data/` (recorded rides, master DB) never goes to external tools or services, except the owner's own Supabase (`tools/publish/`).
- Never screenshot the phone unless MetroMax is the top activity. Phone: Honor X7c over adb.
- Two editions: `user` («مترومکس», id `ir.metromax`, for passengers, `ADMIN_EDITION=false`) and `admin` («مترومکس مدیریت», id `ir.metromax.admin`, survey + management, `ADMIN_EDITION=true`). The admin edition also has the online-data viewer (table list with record counts; tapping a table shows its columns with Persian meanings and a full grid, 100 rows per page, Tehran/Jalali times; it reloads ONLY when the reload button is pressed, never by itself) («مشاهده همه داده‌های دیتابیس آنلاین»: automatic Supabase Auth sign-in with the owner's own admin account, baked into the admin build only from `android/admin-credentials.properties` (git-ignored, written by `tools/publish/create_admin_account.py --yes`; the admin APK must never be given to anyone), `administrators` table + `is_administrator()` + RPC `admin_table_overview`, SQL in `tools/publish/admin_access.sql`; other accounts: `tools/publish/grant_admin.py --email`; session kept in memory only). Keep edition screens in `src/user` and `src/admin` (each defines `createAdminFeatures()`: no reflection); neither `src/main` nor `src/user` may reference a class exclusive to `src/admin`.
- Verification and trial (owner, Dec 2026): step 1 = **Shahkar alone** through Ehrazino, on the server (`kyc_shahkar`; key only in
  Vault via `tools/publish/install_kyc_secrets.py` from the git-ignored `shahkar.txt`; paid per call: 3 tries a day per person,
  a daily cap; never call it from `apply_schema_v2.py`); a match sets `kyc_level` 1. **Doing** it needs a subscription bought with money (`is_paid_pro`: source `purchase` only;
  welcome, invite, admin gifts and Pro for points count as gifts; `app_me.paid_pro`); once verified it stays when Pro ends, and the national code and mobile (typed in
  that card, not in the personal details) never change again (`ProfileRepository.update`); a name never becomes empty again; buying Pro needs no verification. A phone gets **30 days of Pro** (180 for the admin edition; base_setting `welcome_pro_days`/`_admin`; server
  `grant_welcome`, once per phone and edition, at registration or its next sync; a reinstall rejoins the guest, so what is left stays;
  the phone bridges until the first sync, then the server's signed end is final). **Free period** (base_setting `pro_for_all` = 1, on
  since Dec 2026): `is_pro` true for everyone and `Profile.openAccess` opens the Pro features in the app (no Pro badge, no Pro
  avatars, verifying still needs a purchase); cron `pro-for-all-tick` (00:05 Tehran) moves every running subscription's end a day on.
  Verification step 1 is the server's word both ways (`withServerKyc`). No Pro for everyone
  (`trialPro` removed). First start: welcome -> city -> tour (`ui/intro/AppTour`) -> accesses (`AccessSteps`); the same tour
  and missing accesses in the menu's «درباره ما» (`ui/about/AboutScreen`).
- Access (owner, Dec 2026): Pro and verification are **independent** (`profile/Access.kt` `Need`, `AccessPolicy.kt`;
  `AccessTest` spells out the whole table). The app talks to the server with its own guest token (`online/AppAccount`,
  sealed by `security/SecretBox` in the Keystore), reads `base_setting` (`online/BaseSettingsStore`: min version,
  maintenance, `chat_online`/`shops_online`) and section access from the snapshot's `sections`
  (`all_section_isactive_subscription_account`), and sends finished rides through `outbox.db` (`online/SyncWorker` →
  `submit_rides`; the server computes points and medals). Optional app lock (`ui/components/DeviceLock`, Settings).
- Online DB = Supabase (readable names: `docs/ONLINE_DATABASE.md`, `tools/publish/schema_map.py`). The APK holds only the publishable key; RLS: metro tables read-only, `phone_uploads` insert-only. The DB password lives only in `database-connection.txt` (gitignored). The admin edition uploads finished rides via WorkManager (`online/UploadWorker`) then deletes them. `ACCOUNT_API_URL`/`UPDATE_MANIFEST_URL` still blank (invites and APK updates go through Supabase RPCs instead).
- Phone encryption and signatures (Dec 2026): `journal`, `history`, `outbox`, `shops` DBs are SQLCipher with the **raw** key
  (`x'…'`, no key derivation: it cost 5.7 s per first open on the phone; older files are re-keyed once; `adb logcat -s MetroTiming`
  shows open times and the time to the first station) (`net.zetetic:sqlcipher-android:4.13.0`:
  the last one on androidx.sqlite 2.5; open new DBs with `.encrypted(context)` from `data/crypto/EncryptedDatabases.kt`); `metro.db` stays plain.
  Ed25519 (Tink): private key only in `tools/publish/signing-key.txt` (git-ignored; copy in `D:\ALL_Code\_backups_26_Metro`) and Supabase Vault,
  never print or commit it; the app holds the public key (`security/Signatures.kt`). Subscription = `app_entitlement`; metro data bundle =
  `tools/publish/publish_reference.py [--yes]` (only when the owner says). Chat/shops on the server sit behind `base_setting` `chat_online`/`shops_online` (0).
- Server rules (owner, Dec 2026): guests are never removed (`remove_idle_guests` only prunes the registration log), so a phone's
  welcome is used once for good; a reinstall rejoins the phone's guest (`app_register` by device id + edition); odd rides
  are kept with `ride.doubt`, never refused, and earn nothing until an admin approves them (`ride_decide`, admin viewer);
  mission and quiz points also go to the server (`submit_points`); guests only read the chat. Ride points on the phone = the server's
  (`profile/RidePoints.kt`, daily cap); survey-mark points only in the admin edition; points → Pro only on the server
  (`points_to_pro`). Network: `res/xml/network_security_config.xml` (no cleartext, system CAs, supabase.co pins that
  lapse with `expiresOn`: re-check the chain and the pin expiration with each release). PC tools: `online_db.connect` is
  `verify-full` with `tools/publish/supabase-root-2021.crt` (public; valid to 2031).
- Positions are never invented: a station without a real source stays without one.
- Station story (`assets/guide/stories.json`, hand-written from the posters in the workbook's sheet «تصاویر گردشگری»;
  not generated: `guide_workbook.py` does not touch it): only stations with a source have one.
- Station guide (`assets/guide/attractions.json`): places + facilities (toilets, bike parking) from the owner's workbook via
  `python tools/guide_workbook.py <xlsx> [--write]` (doubtful places -> `work/places_doubtful.md`, added only when the owner says).
  GPS evidence for the surface share: `python -m metro_tools gps-report` -> `work/gps_report.md`.

## Build, test, install (Git Bash)
```bash
export JAVA_HOME=/d/DevTools/jdk-17
cd android
./gradlew.bat --offline :app:testUserDebugUnitTest :app:testAdminDebugUnitTest :app:lintUserDebug :app:lintAdminDebug :app:assembleUserDebug :app:assembleAdminDebug
```
- Debug uses Android Studio's local key, a `.debug` package suffix, and the bundled local reference. From the root use
  `python tools/install_android.py` for Debug or `python tools/install_android.py --release` for signed Release, without an AI session.
  Both editions are included by default. See `docs/DEVELOPMENT_SETUP.md` for `--edition`, `--serial`, `--check`, `--build-only` and signing.
- Release uses R8, the published package IDs, server gates, and the owner-supplied signing certificate. `expiresOn` remains
  the Tehran-calendar cutoff, and `metromaxReleaseSignerSha256` can set the public certificate fingerprint.
- Python tools: `cd tools && PYTHONIOENCODING=utf-8 python -m metro_tools <command>`; tests: `python -m unittest discover -s tests`.
- Data pipeline: `pull` (phone exports) — or, for what the admin app uploaded, `python tools/publish/pull_online.py --yes` (downloads `phone_uploads` into `data/incoming`, nothing online is deleted; `tools/publish/inspect_uploads.py` summarises them read-only) — → `update` (= load-seed, import, label, promote, export-app). After any seed change
  check the timetable is still **71 patterns** (59 before the owner's workbook of Nov 2026: `tools/official/excel_timetable.py <xlsx> [--write]` diffs and replaces the tables; Hashtgerd = line 5: «هشتگرد» = شهید قاسم سلیمانی, «ماموت» = شهید فخری زاده, `official.ALIASES`; times past midnight +24 h; a repeated trip number gets a new one; problems in the sheet: `work/excel_issues.txt`). `repair-brt` fixes BRT positions/order. After `fetch-tracks`, `python tools/fill_tracks.py <overpass rails json>` gives the hops it left straight their real course (see its docstring). Back up `data/metro_master.db` first
  (`D:\ALL_Code\_backups_26_Metro`).
- Simulation and gates (no phone needed): `python -m metro_tools simulate [--noise 0.3 --seed 7 --count 2]` writes rides built from the timetable and the known cells to `data/simulated` (replayed by `SimulatedRideTest`, `ScanStressTest` = 8 h of scans, `MapLoadTest`); `python tools/sim/gate.py [--no-gradle] [--phone]` runs every check and writes `work/gate_report.md`; `tools/sim/chaos_phone.py` (location off, network off, process killed on the phone); `tools/sim/journal_size.py`.
- Layout audit (`src/androidTest/.../LayoutAuditTest.kt`): every section under the real top bar, alarm/expired pages and
  the main dialogs, at 7 font-size/width cases, scrolled through; lists CLIP/TRUNC/OFFSCREEN/BELOW/CUT. Emulators only
  (`MetroMax_API36`, see «Emulators» below; there is no Android 9 system image on this PC): `assemble<Edition>Debug
  assemble<Edition>DebugAndroidTest`, install both with `adb -s emulator-NNNN install -r -t`, then
  `am instrument -w -e class ir.metromax.ui.LayoutAuditTest [-e sections live,trip] [-e cases 6] ir.metromax[.admin].debug.test/androidx.test.runner.AndroidJUnitRunner`;
  report: `adb shell run-as <id> cat files/audit/report.txt`; pictures: `/sdcard/Android/data/<id>/files/audit`.
  Never run `connected*AndroidTest` with the phone plugged in (it installs on every device). Known non-problems it
  still lists (about 17 per edition): the guide's line chips `'خط ۱'` as CLIP(width) (a Material chip measuring quirk;
  their pictures are fine). Anything else is real. Also: the upright names under the travel charts' columns are reported as CLIP(width) at large fonts (the audit measures them lying down; check the picture).
- Map pictures (`src/androidTest/.../ui/map/MapVisualTest.kt`, goldens in `src/androidTest/assets/golden`): four fixed frames of
  the real map (city map opening, a station in focus, the schematic map, a way with its destination) compared pixel by pixel
  (8/255 per channel, 0.2 % of the pixels). Valid only for the emulator `MetroMax_API36` (`-gpu swiftshader_indirect`, 400x700 dp)
  and for the data they were recorded with: **record them again after `update` / `import-neshan`**. A missing picture fails and
  writes the new one to `files/mapvisual`. Verify: `gradlew --stop`, `assembleUserDebug assembleUserDebugAndroidTest`, boot the
  emulator (`-memory 2048`), install both with `-s emulator-5554 -r -t`, `am instrument -w -e class ir.metromax.ui.map.MapVisualTest
  ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner`; record with `-e update true`, then `adb pull
  /sdcard/Android/data/ir.metromax.debug/files/mapvisual` and copy the PNGs to the assets folder. It does not cover gestures
  (`MapViewStateTest` does, on the JVM).
- A mark ("I am at station X", `confirmStation`) pins the engine on X and, when it had not announced X yet, announces it at that moment:
  the ride log's `arrived` events carry `by_user=true|false` (since 1.1.78) to tell the engine's own announcements from marks'. To judge
  the engine, replay the scans without marks (`RideReplayTest`) **before** importing the ride with `update` (afterwards it is in-sample).
- Replay a ride (add `-Dmetromax.flips=1` to also print every change of the engine's station next to the stations marked): `ReplayTest` (all rides in `data/processed`, must report 0 wrong arrivals) and `RideReplayTest`
  (one export file with its trip: `-Dmetromax.ride=<file.json>`; report in `android/app/build/reports/ride.txt`).

## Emulators (all on D: since 2026-12-03)
- Devices: `D:\DevTools\avd\<name>.avd`. Their list stays in `C:\Users\asus_gh\.android\avd\<name>.ini`, whose `path=`
  points to D: (the previous `.ini` files: `D:\DevTools\avd\_ini_backup_from_C`). `ANDROID_AVD_HOME` is **not** set and
  must stay unset: set to D: it would hide every device. This project uses `MetroMax_API36` (Android 16) and
  `MetroMax_API21` (Android 5, too old for the app now); the `Hamyar_QA_*` and `Ferekans_Pixel` devices belong to other projects.
- No special command is needed to find them (Android Studio works as before). Headless, from Git Bash:
  ```bash
  cd android && ./gradlew.bat --stop && cd ..          # Gradle and an emulator together run out of memory
  /d/DevTools/Android/sdk/emulator/emulator.exe -avd MetroMax_API36 -port 5580 -no-window -no-audio -no-boot-anim \
      -gpu swiftshader_indirect -memory 2048 -no-snapshot-save        # run in the background
  A=/d/DevTools/Android/sdk/platform-tools/adb.exe
  until [ "$($A -s emulator-5580 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do ping -n 4 127.0.0.1 >/dev/null; done
  $A -s emulator-5580 emu kill                         # when done
  ```
- The phone is often plugged in too: **every** `adb` command names its device (`-s emulator-5580`).
- The emulator refuses to start when D: is short of space (it did with 2 GB free). After `adb emu avd snapshot load`
  the device is away for some seconds: wait for the shell before the next command.

## Pitfalls already paid for
- After assembling a minified Release check Room's `_Impl` really is in the APK (`grep -c data.journal.JournalDatabase_Impl android/app/build/outputs/mapping/<edition>Release/mapping.txt` must be > 0) and launch the app on the phone: an incremental KSP run once left a variant without generated Room classes (the app crashed at start while build, tests and lint were green). Fix: `./gradlew.bat --offline :app:ksp<Edition>ReleaseKotlin --rerun`, then assemble again.
- Android trims leading/trailing spaces of `<string>` values: wrap a value that needs them in straight double quotes (annotated strings built from several pieces).
- Android 9-10: a Kotlin lambda `LocationListener { }` crashes (AbstractMethodError on `onStatusChanged`; default
  methods exist only from Android 11): implement all four methods. Lint's NewApi does not catch this.
- Gradle (4 GB) and an emulator together ran out of memory and killed the emulator: `./gradlew.bat --stop` before
  starting one.
- The 1.1.43 rename also rewrote strings that had to keep the old name (`metroyab.export.v1` in `intake.py`, the
  device-ID salt): a bulk rename must spare format ids, salts and history text.
- Codex helper (`codex exec`, model `gpt-6.1-sol`, effort high; rules, plan-first protocol and report format in `AGENTS.md`, ready-made two-phase prompt in `docs/CODEX_PROMPT.md`): phase 1 = plan only (`-s read-only`), review it, phase 2 = `APPROVED` via `resume --last`; then review the diff and run the full Gradle build/tests yourself (Codex's sandbox cannot see the offline Gradle cache); send fixes with `codex exec resume --last` (output path in Windows form `C:/...`, not `/c/...`). A Codex run in a sandbox cannot run Gradle offline.
- `fetch-osm` rewrites `stations.csv` and `fetch-tracks` / `fill_tracks.py` rewrite `geo_tracks.csv`: both wipe the
  owner's positions and courses (Nov 2026). Rerun `import-neshan <csv> <geojson> --write` after either, then `update`.
- Long heredocs break in Git Bash ("unexpected EOF"): write scripts with the Write tool, then run them.
- Python on this PC prints cp1252: set `PYTHONIOENCODING=utf-8`.
- Scripted edits: assert each replacement matched exactly once; never `rm` sources in the same `&&` chain as a risky step.
- Room reference DB: bump `version` in `ReferenceDatabase.kt` when columns change, compile (writes the schema json), then `export-app`.
- Windows temp-file locks can fail one Python test at cleanup; a real failure names an assertion.
- Scripted edits tend to leave fully-qualified names in code: `python tools/inline_names.py --apply` turns them into imports (then compile).

## Where things are (`android/app/src/main/java/ir/metromax/`)
| Folder | What |
| --- | --- |
| `engine/` | Pure Kotlin: `TrackingEngine` (scan in → estimate + events), `BeliefTracker`, `CellKnowledge`/`EvidenceBuilder`, `TripTracker`, `RouteGuards` (wrong platform, overdue), `EngineConfig` (all knobs) |
| `tracking/alarm/` | Every alarm (destination, line change, wrong way): `AlarmSpec`/`AlarmSpecs` decide, `AlarmSession` follows (pure), `DestinationAlarm` plays, `AlarmAnswers` answers. Scenarios: `docs/proposals/alarm-scenarios.md` |
| `tracking/` | The foreground service and its helpers: `TrackingService` (loop), `ScanJournal` (per-scan record/problems), `RideEvents`, `RideCommands`, `GpsPolicy`, `SurfaceWatch`, `TransferReminder`, `RingWatch`, `BrtWatch`; `contract/` = state shared with the UI |
| `notify/` | Alarm, arrival/near/reminder notices, warnings, overlay banner, volume; every message is built by `Notifications.builder`/`post` |
| `data/` | Room: `reference` (shipped metro DB, v10), `journal` (rides), `shops`; `settings` DataStore |
| `planner/`, `schedule/` | Route planning (walk + BRT + metro), official timetable and train matching |
| `games/` + `ui/games/` | Games for two on one phone (offline), opened from the chat and games section: sudoku duel, 3x3 dooz, nine-piece dooz, reversi (never named after the trademark), dots and boxes; pure rules in `games/` (`GamesTest`) |
| `ui/medals/` | Line medals of every city (`LineMedals` line id -> art; made by `python tools/line_medals_build.py` from `work/Metro_Max_Medals`, overridden by `work/medals_codex/out`: recoloured to the line colours and the Hashtgerd one), drawers per city (current city open; `MetroCatalogTest` checks every line has one), medals section from the profile header: each line's large medal, a filling bar and its stations (the station collection lives only here, not on the competition page) |
| `history/` + `data/history/` + `ui/history/` | The person's own rides, kept on the phone in both editions (`history.db`; never exported or deleted with the recordings): `tracking/RideRecorder` writes them (detected arrivals only, never marks), pure `TravelAnalytics` (Iranian month/year) and `StationCollection` (stamps and line badges, shown in the medals section), section «آنالیز سفرهای من» under the wallet in the profile. Ride and station points come from here |
| `profile/`, `missions/`, `inbox/`, `kyc/`, `chat/`, `quiz/`, `wallet/` | People features; `AccessPolicy.kt` (`Feature` enum) is the single source of who may do what. Menu: notifications = the bell in its header; competition and wallet open from the profile (`Section.inMenu`/`parent`). Points -> Pro days: `profile/PointsExchange` (1000 = 1 day, rank keeps all points); invite reward 500 points + 7 days of Pro |
| `util/Access.kt` | The accesses the app asks for, defined once (settings list, ask-when-needed dialogs and the open-on-settings rule read it) |
| `update/` | In-app update (manifest, checksum, installer) and `Integrity` (signer pin) |
| `ui/` | Compose screens by section; `ui/map/` the map (`MapViewState` = what is seen and every gesture/button transition, `ViewportMath.kt` = its pure screen arithmetic); `ui/components/` shared pieces, `components/permissions/` (gate, panel, location switch) and `components/backgroundguide/` (the animated guide, one job per file) |
| `profile/` ranks | `Ranks.kt` (100 ranks in 10 tiers); each rank has its own medal image `res/drawable-nodpi/medal_NNN.webp` (`Rank.medal`, list in `RankMedals.kt`), both made from the medal SVGs by `python tools/medals_build.py <folder of 001.svg..100.svg>` (headless Chrome, 288x312 WebP); `ui/profile/RankEmblem` draws it |
| `util/` | `Access`, `Permissions`, `PermissionOffers`, `ContextExt.kt` (`openSafely`: every "open a system screen" goes through it), `DeviceReport` |
| `res/values/` | `strings.xml` (shared) + `strings_ride`, `_settings`, `_people`, `_commerce` |

`tools/metro_tools/`: `seed` (load-seed also fits each hop's drawn course to its stations: `course.py`), `intake`, `labeling`, `promote`, `app_export`, `timetable`/`official`, `schematic`,
`brt/` (package: common, fetch, parse, guide, seedio, layout, official; `brt.X` still works) and `brt_repair`; hand data in `data/seed/` (`station_status.csv`,
`line_status.csv`, `service_overrides.csv`, `station_names.csv` (names OSM spells differently), `underground_platforms.csv` (a line's platform underground at an otherwise surface station), `karaj/`, `brt/guide_order.csv`).

## Promo website
- `website/site/` is the static introduction site (upload its contents to object storage; see `website/site/README.txt`). `website/tools/gen_map.py` rebuilds its map from `data/seed`; `website/tools/cdp.py` takes real-browser screenshots. Excluded from graphify. Text rules: no mention of antennas/cells/internet/SIMs, no invented numbers, server features marked "به‌زودی".

## Docs
- History: `docs/PROJECT_HISTORY.md` is an index; read only the period file you need in `docs/history/`. New entries go to the end of
  `06-v1.1.9-onward.md` plus one line in the index.
- **Data design v2 (binding):** `docs/DATABASE_DESIGN.md` (what lives online / on the phone, access table, invites, wallet
  limits, points, outbox); the owner's Persian copy `docs/database-design.html` (regenerate: `python tools/publish/design_html.py`).
  Server: `tools/publish/schema_v2.sql` (additive), applied and self-checked with `python tools/publish/with_password.py
  apply_schema_v2.py --dry-run | --yes | --check` (checks run in a rolled-back transaction). Back up first:
  `with_password.py backup_supabase.py` (tables + functions/policies, into git-ignored `backup/`).
- `docs/proposals/` (roles graph, identity API, signal methods), `docs/RELEASE_HARDENING.md`.
- `graphify-out/GRAPH_REPORT.md`: code graph (`graphify update .` after code changes).
