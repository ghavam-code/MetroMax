# معماری ماژولار MetroMax

مرجع جاری مرز Domain و Android. رفتار محصول، آستانه‌ها، Schema و سیاست دسترسی در این سند عوض نمی‌شوند. تصمیم مالک بر متن این فایل مقدم است.

مبنای ثبت: شاخهٔ `main`، کامیت `1fd345b` (`SV_1.1.153`)، نسخهٔ کاری `1.1.153` (`versionCode` 158). ماژول Gradle همچنان فقط `:app` است. بازبینی مستقل همین نسخه چهار نقص مرز را مشخص کرد؛ اصلاح همان دامنه است.

## ۱. معماری فعلی

برنامه یک اپ اندروید با دو گونهٔ `user` و `admin` است. منطق تشخیص ایستگاه و برنامه‌ریزی مسیر از قبل مدل دامنه می‌گیرند. آداپتر اندروید مشاهده را می‌سازد، سرویس پیش‌زمینه حلقه را نگه می‌دارد، و `notify/` خروجی را پخش می‌کند.

```mermaid
flowchart TD
  UI["Compose UI"] --> VM["ViewModel / AppSession"]
  VM --> Planner["planner TripPlanner"]
  Radio["radio CellScanner"] --> Snap["model RadioSnapshot"]
  GpsAd["sensors GpsTracker"] --> Fix["model GpsFix"]
  Snap --> Svc["tracking TrackingService"]
  Fix --> Svc
  Svc --> Eng["engine TrackingEngine"]
  Eng --> Ev["EngineEvent / Estimate"]
  Ev --> RideEv["RideEvents + AlarmSpecs"]
  RideEv --> Notify["notify Android"]
  Planner --> Svc
  Svc --> Store["data Room SQLCipher"]
  Store --> Sync["online SyncWorker"]
```

جهت وابستگی مطلوب: UI به منطق برنامه، منطق برنامه به Domain، Domain به قرارداد مشاهده. Domain برای اجرا به پیاده‌سازی Android نیاز ندارد.

## ۲. مسئولیت هر بخش

| بخش | مسئولیت امروز |
| --- | --- |
| `engine/` | باور ایستگاه، حرکت، BRT، GPS روزمینی، تماس، پای ترکیبی |
| `model/` | شبکه، `RadioSnapshot`، `GpsFix`، حرکت، شهر |
| `planner/` | مسیر، جایگزین، علاقه‌مندی، لینک مکان |
| `schedule/` | ساعت تهران، جدول، حرکت قطار روی نقشه |
| `games/` | قواعد بازی دونفره روی یک گوشی |
| `history/` | آنالیز سفر و مجموعهٔ ایستگاه |
| `radio/` | اسکن سلول اندروید و نگاشت به `CellObservation` |
| `sensors/` | GPS، فشار، مبدأ شهر؛ `WalkReading` مدل خالص است |
| `tracking/` | سرویس، حلقهٔ اسکن، فرمان سفر، هشدار |
| `notify/` | اعلان، زنگ، ویبره، بنر |
| `data/` | Room، SQLCipher، مخزن مرجع |
| `online/` | حساب، RPC، صف ارسال |
| `security/` | Keystore، امضا، سلامت دستگاه |
| `profile/` | پروفایل و entitlement |
| `ui/` | صفحه و متن |

`data/` در جدول بالا بستهٔ `ir.metromax.data` است، نه پوشهٔ حفاظت‌شدهٔ `data/` در ریشه.

## ۳. نقشهٔ وابستگی‌ها

- Pure Kotlin یا تقریباً خالص: `engine/`، `model/`، `schedule/`، `games/`، `history/`، planner به‌جز `FavouriteTripStore`، هلپرهای فهرست‌شده در بند ۱۸.
- JVM پذیرفته: `PriorityQueue`، `Math.toRadians`، `HashMap.merge`، `java.time`، `HijrahDate`، `kotlinx.serialization`، `java.net` در `PlaceLinks`.
- Android: `radio/`، GPS و فشار، `TrackingService`، بیشتر `notify/`، Room، DataStore، WorkManager، Keystore، Compose.
- ذخیره‌سازی دامنه: `FavouriteTripStore`، `ProfileRepository`، `data/history`.
- شبکه: `PlaceLinkResolve`، `online/`.
- حساس امنیتی: `security/SecretBox`، `AppAccount`، شاهکار سمت سرور.

درصد قابلیت انتقال گزارش نمی‌شود: ماژول KMP و روش اندازه‌گیری بازتولیدپذیر وجود ندارد.

## ۴. مرز Domain و Android

Domain مشاهده را به‌صورت `RadioSnapshot` و `GpsFix` می‌گیرد و `Estimate` و `EngineEvent` می‌دهد. `Context`، `Location`، `CellInfo`، `NotificationManager` و Room DAO داخل `engine/` نیستند.

```mermaid
flowchart LR
  Adapter["Android Adapter"] --> Model["Domain model"]
  Model --> Domain["engine / planner"]
  Domain --> Event["EngineEvent"]
  Event --> Player["notify / service"]
```

برای همهٔ کلاس‌ها Interface ساخته نشده است. قرارداد فقط جایی است که وابستگی پلتفرمی واقعی جدا شده: مدل مشاهده، `RideSink`، `RideHost`.

## ۵. مدل دریافت GPS

```mermaid
flowchart TD
  LM["LocationManager"] --> GpsAd["sensors GpsTracker"]
  GpsAd --> MapFix["GpsTracker.toFix"]
  MapFix --> Fix["model GpsFix"]
  Fix --> Pol["tracking GpsPolicy"]
  Pol --> Eng["engine TrackingEngine / BrtTracker"]
```

`sensors/GpsTracker.toFix` مقدار `android.location.Location` را به `GpsFix` تبدیل می‌کند.

- سرعت و جهت ناموجود: `null`
- دقت ناموجود: `Float.MAX_VALUE`
- نبود فیکس: `GpsFix?` / `GpsQuality.MISSING`
- فیکس ردشده توسط jam: `REJECTED`، نه `MISSING`
- توقف وسیله: `MotionState.STILL`، جدا از نبود GPS

بعضی مسیرهای موتور سرعت ناموجود را با `?: 0f` مثل صفر می‌گیرند (`GpsQuality`، `GpsJamFilter`، `RouteApproach`، `TransitModeDetector`). این رفتار فعلی است و در این مرحله عوض نشده.

`OneShotLocation` همین نگاشت را برای یک فیکس یک‌باره دارد. دامنه `Location` نمی‌بیند.

## ۶. مدل دریافت آنتن

```mermaid
flowchart TD
  TM["TelephonyManager"] --> Scan["radio CellScanner"]
  Scan --> Map["radio CellInfoMapper"]
  Map --> Obs["model CellObservation"]
  Obs --> Snap["model RadioSnapshot"]
  Snap --> Eng["engine TrackingEngine"]
  GpsAd["sensors GpsTracker"] --> Fix["model GpsFix"]
  Fix --> Eng
```

`RadioSnapshot` زمان، سیم‌ها و سلول‌ها را دارد. وضعیت اسکن enum جدا نیست.

| حالت | کجا تفکیک می‌شود |
| --- | --- |
| مجوز مکان | `ScanJournal.problem` → `TrackingProblem.NO_LOCATION_PERMISSION`؛ اسکنر اسنپ‌شات خالی می‌سازد |
| کلید موقعیت / هواپیما | `LOCATION_OFF`، `AIRPLANE` |
| بدون سلول | `NO_CELLS`؛ در تونل به کاربر نشان داده نمی‌شود |
| سلول نامعتبر | `CellInfoMapper` حذف می‌کند |
| کهنه | `ageMs` در `RadioEvidence` و `CallDisruption` |
| unsupported / error | نوع جدا ندارد؛ لیست خالی یا fallback کش |

نبود قابلیت آنتن نباید به‌صورت خودکار سیگنال صفر یا نمونهٔ معتبر تفسیر شود. تغییر این نگاشت رفتار محصول است و به آینده موکول شده.

## ۷. مدیریت حسگرهای حرکتی

حرکت قطار از رادیو می‌آید (`SignalMotion`)، نه از شتاب‌سنج. `WalkReading` در `sensors/WalkSensor.kt` نوع کاتلین خالص است. حلقهٔ فعلی همیشه `WalkReading.None` می‌گذارد. `PressureSensor` آداپتر `SensorEvent` است.

## ۸. مدیریت زمان

سه مفهوم جدا می‌مانند:

1. ساعت تقویمی: `TehranClock` در `schedule/Timetable.kt`، `java.time`، تعطیلات.
2. زمان یکنواخت: `SystemClock.elapsedRealtime` برای حلقه، سن GPS، timeout ورود.
3. زمان سرور: OTP، اشتراک، `Entitlement.serverTimeMs`.

موتور ساعت سیستم را نمی‌خواند؛ زمان از `snapshot.timeMillis` می‌آید. Clock سراسری اضافه نشده است. `java.time` با کتابخانهٔ جدید عوض نشده.

## ۹. مسیر تصمیم‌گیری ردیابی

`TrackingService` سرویس پیش‌زمینه است: lifecycle، wake lock، مجوز، شنونده. موتور و هلپرهای خالص تصمیم می‌گیرند. `scanOnce` هنوز ترتیب محصول را نگه می‌دارد (تماس، تشخیص وسیله، هشدار نزدیکی، reroute، تحویل پای ترکیبی، GPS جایگزین در تماس). استخراج آن به تست مشخصه‌سازی کافی نیاز دارد و انجام نشده.

`TrackingServiceDependencies` مرز ساخت وابستگی سرویس است و `tripSession` را به‌صورت `LazyTripSession` می‌دهد. ساختن این نگهدارنده `AppSession` را باز نمی‌کند. `scanOnce` نشست را فقط داخل همان شرط قبلی reroute می‌خواند: سفر فعال، ردیابی روشن، زنگ خاموش، دادهٔ مرجع موجود.

BRT با GPS تنها دنبال می‌شود (`BrtTracker`). سلول خیابان نگه داشته یا برچسب نمی‌شود.

## ۱۰. مسیر مسیریابی

```mermaid
flowchart TD
  UI["Trip UI"] --> Session["AppSession"]
  Session --> Planner["TripPlanner.plan"]
  Planner --> Way["PlannedWay / GuidedWay"]
  Way --> Track["TrackingService trip"]
  Link["PlaceLinks.parse"] --> Session
  Resolve["PlaceLinkResolve.resolve"] --> Session
```

جهت مجاز: `AppSession` به `PlaceLinks` و `PlaceLinkResolve`؛ `PlaceLinkResolve` به `PlaceLinks`. جهت ممنوع: `PlaceLinks` به `PlaceLinkResolve`. `PlaceLinks.kt` بدون فایل resolver و بدون HTTP کامپایل می‌شود.

`TripPlanner` و `MetroNetwork.plan` از `PriorityQueue` استفاده می‌کنند. این به‌تنهایی ایراد نیست و جایگزین دستی نشده. `FavouriteTrips` قواعد خالص است؛ `FavouriteTripStore` آداپتر Room/DataStore است. `PlaceLinks.parse` متن را می‌خواند؛ `PlaceLinkResolve` لینک کوتاه را با HTTPS، میزبان مجاز، حداکثر ۵ پرش و timeout شش ثانیه دنبال می‌کند و مختصات را با `PlaceLinks` می‌خواند. `AppSession.placeFrom` پس از `Short` همان resolve را روی `Dispatchers.IO` اجرا می‌کند. Facade روی `PlaceLinks` نماند چون مصرف‌کنندهٔ محصول فقط `AppSession` است. `AutomaticRerouting.correctedRoute` از اعمال روی session جداست.

## ۱۱. اعلان‌ها و خروجی‌های پلتفرمی

```mermaid
flowchart TD
  Eng["EngineEvent"] --> Spec["AlarmSpecs / RideNotices"]
  Spec --> Events["RideEvents"]
  Events --> Alarm["DestinationAlarm"]
  Events --> Arrive["ArrivalAlerts"]
  Events --> Warn["WarningAlerts"]
  Events --> Live["LiveNotification"]
```

تصمیم نوع هشدار در `AlarmSession` و `AlarmSpecs` است. پخش در `notify/`. متن فارسی هنوز در `RideEvents` با `host.context.getString` ساخته می‌شود. اعلان به جدول حرکت وابسته نیست.

## ۱۲. مرز ذخیره‌سازی

منطق دامنه با مدل شبکه و سفر کار می‌کند. باز کردن، رمز، DAO، مهاجرت و کلید با آداپتر اندروید است: SQLCipher، Keystore، `EncryptedDatabases`.

Schema، نسخهٔ Room، نام فایل، کلید و فرمت ضبط عوض نشده‌اند. برای هر Entity مدل تکراری ساخته نشده. `ReferenceData` شکل دامنه دارد و کپی مکرر کل شبکه در هر رویداد لازم نیست.

## ۱۳. مرز شبکه و Supabase

قرارداد RPC و سیاست سرور دست نخورده است. منطق امنیتی سرور به کلاینت نیامده. کلاینت با مهمان و کلید publishable حرف می‌زند. صف `outbox` مالک ارسال سفر تمام‌شده است. `PlaceLinks.parse` از شبکه جداست؛ `PlaceLinkResolve.resolve` تنها فراخوانی شبکهٔ برنامه‌ریز است.

## ۱۴. مدیریت قابلیت‌های دستگاه

امروز سه لایه کاملاً جدا نیستند:

- قابلیت سیستم: `util/Access` و `Permissions`
- entitlement: `profile.Access` / `Need` / `AccessPolicy`
- روشن بودن بخش سرور: `Need? = null` داخل همان نقشهٔ `rules`

مدل `PlatformCapabilities` ساخته نشده است. پشتیبانی سخت‌افزار با مجوز کاربر یکی فرض نشده، ولی نوع جدا هم ندارد. هیچ قابلیت Android در این مرحله خاموش نشده.

## ۱۵. مدیریت دسترسی Free و Pro

`AccessPolicy` جدول Feature را نگه می‌دارد. Pro و تأیید هویت مستقل‌اند. `openAccess` دورهٔ رایگان است و `isPro` را true نمی‌کند. `tools/gen_access_html.py` همان enum `Feature` را می‌خواند. سیاست Free/Pro و `pro_for_all` عوض نشده. شرط iOS به کد محصول اضافه نشده.

## ۱۶. ساختار Dependency Injection

`MetroApp` یک `AppContainer` دستی می‌سازد. Framework تزریق اضافه نشده. اشیای بلندعمر `applicationContext` نگه می‌دارند. `PassengerLogin` کل کانتینر را می‌گیرد. `ChatHub` همان لحظهٔ ساخت شروع می‌شود. این‌ها برای بازنویسی این مرحله انتخاب نشدند.

## ۱۷. قوانین توسعهٔ قابلیت جدید

1. اگر قابلیت مشاهده یا تصمیم است، مدل را در `model/` یا `engine/` بنویسید و آداپتر را در `radio/`، `sensors/` یا `notify/` بگذارید.
2. `engine/`، `model/`، `schedule/`، `games/` و `history/` نباید `android.*`، `androidx.*`، UI یا `TrackingService` بگیرند.
3. متن فارسی در `res/values/strings*.xml` بماند. Domain معنی برگرداند؛ UI متن را نشان دهد. استثنای فعلی: `@StringRes` در `Need` و چند مدل پروفایل.
4. ساعت را به تابع بدهید اگر منطق قابل تست است. Clock عمومی نسازید.
5. آستانه، ترتیب رویداد و فرمت ضبط را بدون آزمون میدانی عوض نکنید.
6. ماژول Gradle جدید، KMP و Interface سراسری بدون نیاز واقعی نسازید.
7. متن کاربر از آنتن، سلول یا روش تشخیص حرف نزند.

## ۱۸. نحوهٔ اجرای تست معماری

```powershell
$env:JAVA_HOME='D:/DevTools/jdk-17'
cd android
.\gradlew.bat --offline --max-workers=1 :app:testUserDebugUnitTest --tests ir.metromax.ArchitectureBoundaryTest
```

فایل: `android/app/src/test/java/ir/metromax/ArchitectureBoundaryTest.kt`.

پوشه‌ها: `engine/`، `model/`، `schedule/`، `games/`، `history/`، `tracking/alarm/`، `tracking/contract/`.

فایل‌های اضافه: planner خالص فهرست‌شده، `PlaceLinks.kt`، هلپرهای tracking خالص، `sensors/WalkSensor.kt`، `notify/RideNotices.kt`.

ممنوع: `android.`، `androidx.`، `ir.metromax.ui`، `TrackingService`، `R.string`، `ir.metromax.R`، `androidx.room`، importی که به `Dao` ختم شود، به‌علاوهٔ آداپترهای مستقیم `PlaceLinkResolve`، `FavouriteTripStore`، `CellScanner`، `GpsTracker`، `DestinationAlarm`، `LiveNotification`، `OverlayBanner`، `JournalDatabase`، `HistoryDatabase`، `ReferenceDatabase`، `EncryptedDatabases`.

پکیج‌های مخلوط مثل `sensors/` و `planner/` یکجا ممنوع نیستند. `WalkReading` و `PlaceLinks` مجاز می‌مانند. ممنوعیت کلی `androidx.*` برای همین مجموعهٔ اسکن عمدی است؛ امروز هیچ‌کدام از این فایل‌ها AndroidX ندارند. اگر بعداً فقط annotation لازم شود، مثبت کاذب ممکن است.

`java.*` ممنوع نیست. `profile/` و `missions/` با این قاعده بسته نشده‌اند چون `@StringRes` آنجا عمدی است.

اسکن متنی است، نه کامپایلر. کامنت خطی، بلوکی تودرتو و KDoc حذف می‌شوند. متن داخل رشته و کاراکتر وابستگی نیست. عبارت داخل `${...}` و `$name` کد است و بررسی می‌شود. نام ساخته‌شده با reflection دیده نمی‌شود. فقط وابستگی مستقیم دیده می‌شود، نه زنجیرهٔ غیرمستقیم. مسیر از `metromax.repo` یا بالا رفتن از working directory پیدا می‌شود، بدون مسیر مطلق ویندوز. فایل تولیدی بررسی نمی‌شود. Fixtureهای مثبت و منفی داخل همان تست هستند و سورس واقعی را خراب نمی‌کنند.

## ۱۹. وابستگی‌های پذیرفته‌شدهٔ JVM

- `java.util.PriorityQueue` در `TripPlanner` و `MetroNetwork.plan`
- `Math.toRadians` در `Gps.kt`، `MapPlane.kt`، `CityRegions.kt`
- `HashMap.merge` / `computeIfPresent` در `CellKnowledge`
- `replaceAll` در `SurfaceGps`
- `@Volatile` در `GpsPositioning`
- `java.time` و `HijrahDate` در `schedule/` و آنالیز
- `kotlinx.serialization`
- `java.net.URI` و `URLDecoder` در `PlaceLinks.parse`
- `HttpURLConnection` در `PlaceLinkResolve`

این‌ها استقلال از Android را نمی‌شکنند، ولی سازگاری Kotlin Common را هم ثابت نمی‌کنند. جایگزینی‌شان فقط هنگام مهاجرت واقعی چندسکویی است.

## ۲۰. مواردی که عمداً به آینده موکول شده‌اند

- enum وضعیت اسکن به‌جای اسنپ‌شات خالی
- برداشتن `@StringRes` از مدل دسترسی و مأموریت
- Clock تزریقی در سرویس
- جدا کردن متن هشدار از `RideHost.context`
- استخراج `scanOnce` فقط با تست مشخصه‌سازی
- برداشتن `Context` از `FavouriteTripStore` پس از پایان مهاجرت DataStore
- یکسان کردن دروازه‌های دقت `۰`

## ۲۱. مسیر مهاجرت احتمالی به KMP

```mermaid
flowchart TD
  Now["Android :app today"] --> Keep["Keep engine model planner"]
  Later["Future shared module"] --> Keep
  Later --> IosAd["iOS adapters"]
  Later --> DeskAd["Desktop adapters"]
  Now --> AndAd["Android radio sensors notify"]
```

ترتیب پیشنهادی فقط وقتی مالک توسعهٔ پلتفرم دیگر را شروع کند:

1. ماژول مشترک برای پوشه‌هایی که امروز تست مرز را پاس می‌کنند.
2. جایگزینی APIهای JVM پذیرفته اگر هدف Native باشد.
3. آداپتر مشاهده و اعلان برای پلتفرم جدید.
4. UI جدا بماند مگر Compose Multiplatform جداگانه تصویب شود.

موفقیت `ArchitectureBoundaryTest` به‌تنهایی سازگاری Kotlin Common / KMP را اثبات نمی‌کند. آن تست فقط نبود وابستگی مستقیم Android و آداپترهای نام‌برده را در مجموعهٔ اسکن‌شده نشان می‌دهد. تا روز مهاجرت، ماژول `shared` ساخته نمی‌شود.

## ۲۲. بخش‌هایی که در آینده به پیاده‌سازی اختصاصی iOS نیاز دارند

- اسکن سلول یا جایگزین مشاهده، اگر پلتفرم معادل نداشته باشد
- Core Location و فیلتر jam در مرز آداپتر
- حسگر فشار اگر استفاده شود
- اعلان، زنگ پس‌زمینه، ویبره
- Keystore معادل، پشتیبان امن
- پرداخت فروشگاه
- مجوزها و پس‌زمینه
- ورود، OTP و شاهکار همان قرارداد سرور را نگه می‌دارند؛ UI و ذخیرهٔ توکن پلتفرمی می‌شوند

هیچ‌کدام در این نسخه پیاده نشده است.

## آمادگی چندزبانه، بدون ترجمه

`Theme.kt` جهت را `LayoutDirection.Rtl` ثابت می‌کند. منابع در `values/` هستند. ایستگاه `nameFa` و `nameEn` دارد. جست‌وجو، اعلان و صدای ایستگاه امروز فارسی‌اند. `values-en` ساخته نشده و زبان پیش‌فرض عوض نشده.

## گزینهٔ Gradle

گزینهٔ A اجرا شده: یک ماژول `:app`، مرز پکیج، تست معماری. گزینهٔ B و C (ماژول JVM یا چند ماژول) هزینه و ریسک بیش از سود فعلی دارند و ساخته نشدند.
