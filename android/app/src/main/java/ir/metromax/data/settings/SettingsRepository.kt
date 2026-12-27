package ir.metromax.data.settings

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ir.metromax.model.AppLanguage
import ir.metromax.model.City
import ir.metromax.model.LanguageApply
import ir.metromax.model.LanguageMigration
import ir.metromax.model.LocaleSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID
import ir.metromax.data.reference.LegacyBrtIds
import ir.metromax.planner.RecentOrigins

data class AppSettings(
    /** Seconds between two radio scans while tracking. */
    val scanIntervalSeconds: Int = 3,
    /** Record scans while tracking (always on in survey mode). */
    val recordTrips: Boolean = true,
    val arrivalHeadsUp: Boolean = true,
    val arrivalVibrate: Boolean = true,
    /** A short sound at each station (off by default) and the station's name said aloud (off). */
    val arrivalSound: Boolean = false,
    val arrivalSpeak: Boolean = false,
    /** Loudness of the station chime and voice, percent; independent of the phone's volume setting. */
    val arrivalVolume: Int = 40,
    /** Sound of the station chime: a ringtone or music file (null = the phone's notification sound). */
    val arrivalSoundUri: String? = null,
    /** Floating banner over other apps (needs "display over other apps"). */
    val arrivalOverlay: Boolean = false,
    val alarmStopsBefore: Int = 1,
    val alarmSound: Boolean = true,
    /** Destination and line-change alerts: the notification, and the name said aloud (off). */
    val alarmNotify: Boolean = true,
    val alarmFullScreen: Boolean = true,
    val alarmSpeak: Boolean = false,
    /** The alarm is turned off by answering a one-digit sum (so a half-asleep tap does not end it). */
    val alarmQuiz: Boolean = false,
    /** Five minutes into a line change, say once more which platform to take. */
    val transferReminder: Boolean = true,
    /**
     * The user says they allowed background running in the phone maker's settings (Android
     * cannot read that setting). Cleared again when the scans are seen frozen anyway.
     */
    val oemBackgroundConfirmed: Boolean = false,
    /** After each detected station, ask the user "is this right?" (answers are logged). */
    val askFeedback: Boolean = false,
    /** [ThemeMode] name; the phone's light/dark setting by default. */
    val themeMode: String = ThemeMode.SYSTEM.name,
    /** Destination alarm sound: a ringtone or music file URI (null = the phone's alarm sound). */
    val alarmSoundUri: String? = null,
    /** Alarm loudness, percent of the alarm stream. */
    val alarmVolume: Int = 40,
    val alarmVibrate: Boolean = true,
    /** Up to three stations kept at hand in the trip section. */
    val pinnedOrigins: List<Int> = emptyList(),
    val recentOrigins: Map<String, List<Int>> = emptyMap(),
    val pinnedDestinations: List<Int> = emptyList(),
    /** [ir.metromax.model.City] id: whose metro the app shows. */
    val city: String = City.Default.id,
    /** The first-start welcome (city, then each access) was gone through or skipped. */
    val introDone: Boolean = false,
    /** The wallet, the profile and what opens from it ask for the phone's own lock (owner, Dec 2026). */
    val deviceLock: Boolean = false,
    /** [AppLanguage] tag. Persian until the passenger confirms otherwise. */
    val language: String = AppLanguage.Default.tag,
    /** The first-run language page was confirmed. Separate from [introDone]. */
    val languageConfirmed: Boolean = false,
    /**
     * DataStore already holds a language whose mirror or LocaleManager apply has not finished.
     * Missing on older installs: treated as false.
     */
    val languageApplyPending: Boolean = false,
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() })

class SettingsRepository(private val context: Context) {

    private object Keys {
        val scanInterval = intPreferencesKey("scan_interval_s")
        val recordTrips = booleanPreferencesKey("record_trips")
        val headsUp = booleanPreferencesKey("arrival_heads_up")
        val vibrate = booleanPreferencesKey("arrival_vibrate")
        val overlay = booleanPreferencesKey("arrival_overlay")
        val alarmStopsBefore = intPreferencesKey("alarm_stops_before")

        /** Set once the "alarm only at the destination" default (Nov 2026) was applied. */
        val alarmDefaultV2 = booleanPreferencesKey("alarm_default_v2")
        val alarmSound = booleanPreferencesKey("alarm_sound")
        val arrivalSound = booleanPreferencesKey("arrival_sound")
        val arrivalSpeak = booleanPreferencesKey("arrival_speak")
        val arrivalVolume = intPreferencesKey("arrival_volume")
        val arrivalSoundUri = stringPreferencesKey("arrival_sound_uri")
        val alarmNotify = booleanPreferencesKey("alarm_notify")
        val alarmFullScreen = booleanPreferencesKey("alarm_full_screen")
        val alarmSpeak = booleanPreferencesKey("alarm_speak")
        val alarmQuiz = booleanPreferencesKey("alarm_quiz")
        val transferReminder = booleanPreferencesKey("transfer_reminder")
        val oemBackground = booleanPreferencesKey("oem_background_confirmed")
        val askFeedback = booleanPreferencesKey("ask_feedback")
        val themeMode = stringPreferencesKey("theme_mode")
        val alarmSoundUri = stringPreferencesKey("alarm_sound_uri")
        val alarmVolume = intPreferencesKey("alarm_volume")
        val alarmVibrate = booleanPreferencesKey("alarm_vibrate")
        val pinsOrigin = stringPreferencesKey("pinned_origins")
        val recentOrigins = stringPreferencesKey("recent_origins")
        val pinsDestination = stringPreferencesKey("pinned_destinations")
        val deviceId = stringPreferencesKey("device_id")
        val city = stringPreferencesKey("metro_city")
        val introDone = booleanPreferencesKey("intro_done")
        val deviceLock = booleanPreferencesKey("device_lock")
        val language = stringPreferencesKey("app_language")
        val languageConfirmed = booleanPreferencesKey("language_confirmed")
        val languageMigrationDone = booleanPreferencesKey("language_migration_v1_done")
        val languageApplyPending = booleanPreferencesKey("language_apply_pending")
        val brtLegacyMigrated = booleanPreferencesKey("brt_legacy_ids_v1")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    private val migratedFlag = MutableStateFlow(false)
    /** True after [migrate] has finished, so the language page is not shown to a previous install. */
    val migrated: Flow<Boolean> = migratedFlag
    private val languageLock = Mutex()

    /**
     * Run once per start: writes the default pre-alarm (one stop before, owner Dec 2026), then
     * migrates language once (`language_migration_v1_done`). The Android locale override is read
     * before anything is written back to the system.
     */
    suspend fun migrate() {
        languageLock.withLock {
            try {
                context.dataStore.edit { p ->
                    if (p[Keys.alarmDefaultV2] != true) {
                        p[Keys.alarmStopsBefore] = AppSettings().alarmStopsBefore
                        p[Keys.alarmDefaultV2] = true
                    }
                    if (p[Keys.brtLegacyMigrated] != true && LegacyBrtIds.installed()) {
                        migrateLegacyBrtIds(p)
                        p[Keys.brtLegacyMigrated] = true
                    }
                    val decision = LanguageMigration.decide(
                        LanguageMigration.Input(
                            migrationDone = p[Keys.languageMigrationDone] == true,
                            languageConfirmed = p[Keys.languageConfirmed],
                            languageTag = p[Keys.language],
                            introDone = p[Keys.introDone] == true,
                            hasCity = p[Keys.city] != null,
                            hasTheme = p[Keys.themeMode] != null,
                            hasDeviceLock = p[Keys.deviceLock] != null,
                        )
                    )
                    if (decision.markDone) p[Keys.languageMigrationDone] = true
                    if (decision.confirmed) {
                        p[Keys.language] = decision.language.tag
                        p[Keys.languageConfirmed] = true
                    }
                }
                val now = current()
                val stored = AppLanguage.of(now.language)
                // An unfinished in-app apply must finish from DataStore, not adopt a stale system list.
                if (now.languageApplyPending && now.languageConfirmed) {
                    applyLanguageLocked(stored)
                } else {
                    val read = AppLocale.systemOverrideRead(context)
                    // A getter failure is not an empty list and must not adopt or crash start.
                    val override = if (read.failed) null else read.language
                    val sync = LocaleSync.onStart(
                        LocaleSync.Input(
                            confirmed = now.languageConfirmed,
                            stored = stored,
                            systemOverride = override,
                        )
                    )
                    // wrap already follows a confirmed Android override; do not write the stale
                    // stored language over AppLocale.current and the unknown-name strings.
                    if (sync.adoptOverride) applyLanguageLocked(sync.language)
                    else persistMirror(stored, now.languageConfirmed)
                }
            } finally {
                migratedFlag.value = true
            }
        }
    }

    /**
     * Another city is not involved: language is its own setting.
     * Returns true when the activity must be recreated by the caller.
     */
    suspend fun setLanguage(language: AppLanguage): Boolean = languageLock.withLock {
        applyLanguageLocked(language)
    }

    private suspend fun applyLanguageLocked(language: AppLanguage): Boolean {
        val now = current()
        val same = now.languageConfirmed && AppLanguage.of(now.language) == language
        if (same && applyComplete(now, language)) return false
        if (!same) {
            context.dataStore.edit { p ->
                p[Keys.language] = language.tag
                p[Keys.languageConfirmed] = true
                p[Keys.languageMigrationDone] = true
                p[Keys.languageApplyPending] = true
            }
        } else if (!now.languageApplyPending) {
            context.dataStore.edit { it[Keys.languageApplyPending] = true }
        }
        persistMirror(language, confirmed = true)
        val sync = LocaleSync.afterInAppChoice(language)
        val recreate = if (sync.writeSystemLocales) AppLocale.applySystemLocales(context, language) else true
        context.dataStore.edit { it[Keys.languageApplyPending] = false }
        return recreate
    }

    /** True when DataStore, the mirror and, on API 33+, LocaleManager already match [language]. */
    fun applyComplete(settings: AppSettings, language: AppLanguage): Boolean =
        LanguageApply.complete(applyState(settings, language))

    /** Snapshot used to decide whether a language choice is already fully applied. */
    fun applyState(settings: AppSettings, language: AppLanguage = AppLanguage.of(settings.language)): LanguageApply.State {
        val read = AppLocale.systemOverrideRead(context)
        return LanguageApply.State(
            stored = AppLanguage.of(settings.language),
            confirmed = settings.languageConfirmed,
            mirrorMatches = AppLocale.mirrorMatches(context, language, confirmed = settings.languageConfirmed),
            systemOverride = if (read.failed) null else read.language,
            checksSystemLocales = Build.VERSION.SDK_INT >= 33,
            pending = settings.languageApplyPending,
            systemReadFailed = read.failed,
        )
    }

    /** DataStore is already the source of truth; a failed mirror write is retried on the next start. */
    private suspend fun persistMirror(language: AppLanguage, confirmed: Boolean) {
        val written = withContext(Dispatchers.IO) { AppLocale.persist(context, language, confirmed) }
        if (!written) throw LocaleMirrorException()
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun city(): City = City.of(context.dataStore.data.first()[Keys.city])

    /** Archive both ordered lists and restore the target city in the same DataStore transaction.
     * The unscoped keys remain the active city mirror, including legacy installs before the first switch. */
    suspend fun setCity(city: City) = languageLock.withLock {
        context.dataStore.edit { p ->
            val old = City.of(p[Keys.city]).id
            if (old != city.id) {
                for (key in listOf(Keys.pinsOrigin, Keys.pinsDestination)) {
                    p[stringPreferencesKey("${key.name}.$old")] = p[key].orEmpty()
                    p[key] = p[stringPreferencesKey("${key.name}.${city.id}")].orEmpty()
                }
                p[Keys.city] = city.id
            }
        }
        Unit
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        languageLock.withLock {
        var before = AppSettings()
        var saved = AppSettings()
        context.dataStore.edit { p ->
            before = p.toSettings()
            val new = transform(before)
            saved = new
            p[Keys.scanInterval] = new.scanIntervalSeconds.coerceIn(1, 30)
            p[Keys.recordTrips] = new.recordTrips
            p[Keys.headsUp] = new.arrivalHeadsUp
            p[Keys.vibrate] = new.arrivalVibrate
            p[Keys.overlay] = new.arrivalOverlay
            p[Keys.alarmStopsBefore] = new.alarmStopsBefore.coerceIn(0, 3)
            p[Keys.alarmSound] = new.alarmSound
            p[Keys.arrivalSound] = new.arrivalSound
            p[Keys.arrivalSpeak] = new.arrivalSpeak
            p[Keys.arrivalVolume] = new.arrivalVolume.coerceIn(10, 100)
            if (new.arrivalSoundUri != null) p[Keys.arrivalSoundUri] =
                new.arrivalSoundUri else p.remove(Keys.arrivalSoundUri)
            p[Keys.alarmNotify] = new.alarmNotify
            p[Keys.alarmFullScreen] = new.alarmFullScreen
            p[Keys.alarmSpeak] = new.alarmSpeak
            p[Keys.alarmQuiz] = new.alarmQuiz
            p[Keys.transferReminder] = new.transferReminder
            p[Keys.oemBackground] = new.oemBackgroundConfirmed
            p[Keys.askFeedback] = new.askFeedback
            p[Keys.themeMode] = new.themeMode
            if (new.alarmSoundUri != null) p[Keys.alarmSoundUri] = new.alarmSoundUri else p.remove(
                Keys.alarmSoundUri
            )
            p[Keys.alarmVolume] = new.alarmVolume.coerceIn(10, 100)
            p[Keys.alarmVibrate] = new.alarmVibrate
            p[Keys.pinsOrigin] = new.pinnedOrigins.take(3).joinToString(",")
            p[Keys.recentOrigins] = RecentOrigins.encode(new.recentOrigins)
            p[Keys.pinsDestination] = new.pinnedDestinations.take(3).joinToString(",")
            val cityId = City.of(new.city).id
            p[stringPreferencesKey("${Keys.pinsOrigin.name}.$cityId")] = p[Keys.pinsOrigin].orEmpty()
            p[stringPreferencesKey("${Keys.pinsDestination.name}.$cityId")] = p[Keys.pinsDestination].orEmpty()
            p[Keys.city] = cityId
            p[Keys.introDone] = new.introDone
            p[Keys.deviceLock] = new.deviceLock
            p[Keys.language] = AppLanguage.of(new.language).tag
            p[Keys.languageConfirmed] = new.languageConfirmed
            p[Keys.languageApplyPending] = new.languageApplyPending
        }
        if (saved.language != before.language || saved.languageConfirmed != before.languageConfirmed) {
            persistMirror(AppLanguage.of(saved.language), saved.languageConfirmed)
        }
        }
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            // Fixed: the scan interval is not the user's to change, and rides are always recorded for the data check.
            scanIntervalSeconds = d.scanIntervalSeconds,
            recordTrips = true,
            arrivalHeadsUp = this[Keys.headsUp] ?: d.arrivalHeadsUp,
            arrivalVibrate = this[Keys.vibrate] ?: d.arrivalVibrate,
            arrivalOverlay = this[Keys.overlay] ?: d.arrivalOverlay,
            alarmStopsBefore = this[Keys.alarmStopsBefore] ?: d.alarmStopsBefore,
            alarmSound = this[Keys.alarmSound] ?: d.alarmSound,
            arrivalSound = this[Keys.arrivalSound] ?: d.arrivalSound,
            arrivalSpeak = this[Keys.arrivalSpeak] ?: d.arrivalSpeak,
            arrivalVolume = this[Keys.arrivalVolume] ?: d.arrivalVolume,
            arrivalSoundUri = this[Keys.arrivalSoundUri],
            alarmNotify = this[Keys.alarmNotify] ?: d.alarmNotify,
            alarmFullScreen = this[Keys.alarmFullScreen] ?: d.alarmFullScreen,
            alarmSpeak = this[Keys.alarmSpeak] ?: d.alarmSpeak,
            alarmQuiz = this[Keys.alarmQuiz] ?: d.alarmQuiz,
            transferReminder = this[Keys.transferReminder] ?: d.transferReminder,
            oemBackgroundConfirmed = this[Keys.oemBackground] ?: d.oemBackgroundConfirmed,
            askFeedback = this[Keys.askFeedback] ?: d.askFeedback,
            themeMode = this[Keys.themeMode] ?: d.themeMode,
            alarmSoundUri = this[Keys.alarmSoundUri],
            alarmVolume = this[Keys.alarmVolume] ?: d.alarmVolume,
            alarmVibrate = this[Keys.alarmVibrate] ?: d.alarmVibrate,
            pinnedOrigins = this[Keys.pinsOrigin].orEmpty().split(',')
                .mapNotNull { it.toIntOrNull() }.take(3),
            recentOrigins = RecentOrigins.decode(this[Keys.recentOrigins].orEmpty()),
            pinnedDestinations = this[Keys.pinsDestination].orEmpty().split(',')
                .mapNotNull { it.toIntOrNull() }.take(3),
            city = City.of(this[Keys.city]).id,
            introDone = this[Keys.introDone] ?: d.introDone,
            deviceLock = this[Keys.deviceLock] ?: d.deviceLock,
            language = AppLanguage.of(this[Keys.language] ?: d.language).tag,
            languageConfirmed = this[Keys.languageConfirmed] ?: d.languageConfirmed,
            languageApplyPending = this[Keys.languageApplyPending] == true,
        )
    }

    /**
     * Rewrites unique retired BRT ids now. The success flag is written only after the map is loaded,
     * so a start that ran before the table was ready can finish on the next call.
     */
    suspend fun applyLegacyBrtIds() {
        languageLock.withLock {
            context.dataStore.edit { p ->
                if (!LegacyBrtIds.installed()) return@edit
                migrateLegacyBrtIds(p)
                p[Keys.brtLegacyMigrated] = true
            }
        }
    }

    /** Rewrites unique retired BRT ids in pins and recents; ambiguous ids stay as stored. */
    private fun migrateLegacyBrtIds(p: MutablePreferences) {
        fun rewrite(raw: String?): String =
            LegacyBrtIds.migrate(raw.orEmpty().split(',').mapNotNull { it.toIntOrNull() })
                .joinToString(",")
        p[Keys.pinsOrigin] = rewrite(p[Keys.pinsOrigin])
        p[Keys.pinsDestination] = rewrite(p[Keys.pinsDestination])
        val recents = RecentOrigins.decode(p[Keys.recentOrigins].orEmpty())
            .mapValues { (_, ids) -> LegacyBrtIds.migrate(ids) }
        p[Keys.recentOrigins] = RecentOrigins.encode(recents)
        for (city in City.entries) {
            val origin = stringPreferencesKey("${Keys.pinsOrigin.name}.${city.id}")
            val dest = stringPreferencesKey("${Keys.pinsDestination.name}.${city.id}")
            if (p[origin] != null) p[origin] = rewrite(p[origin])
            if (p[dest] != null) p[dest] = rewrite(p[dest])
        }
    }

    /** Random per-install id; identifies this phone's exports without any personal data. */
    /**
     * The install's id. It is derived from the phone's ANDROID_ID, so removing and installing the app
     * again gives the same id (it changes only with a factory reset or another signing key). The id
     * is a hash: the ANDROID_ID itself never leaves the phone.
     */
    suspend fun deviceId(): String {
        val stable = stableDeviceId()
        if (stable != null) {
            if (context.dataStore.data.first()[Keys.deviceId] != stable) context.dataStore.edit {
                it[Keys.deviceId] = stable
            }
            return stable
        }
        // No usable ANDROID_ID (very rare): a random id kept until the app is removed.
        context.dataStore.data.first()[Keys.deviceId]?.let { return it }
        val id = UUID.randomUUID().toString().replace("-", "")
        context.dataStore.edit { p -> if (p[Keys.deviceId] == null) p[Keys.deviceId] = id }
        return context.dataStore.data.first()[Keys.deviceId]!!
    }

    // The id is a salted hash of ANDROID_ID, made on purpose to survive a reinstall; the raw value never leaves the phone.
    @SuppressLint("HardwareIds")
    private fun stableDeviceId(): String? {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        // Blank, or the one value a buggy Android 2.2 build gave every phone.
        if (raw.isNullOrBlank() || raw == "9774d56d682e549c") return null
        val digest =
            MessageDigest.getInstance("SHA-256").digest("metroyab-device:$raw".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}
