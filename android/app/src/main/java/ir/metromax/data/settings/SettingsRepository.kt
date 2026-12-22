package ir.metromax.data.settings

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ir.metromax.model.AppLanguage
import ir.metromax.model.City
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.util.UUID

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
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    private val migratedFlag = MutableStateFlow(false)
    /** True after [migrate] has finished, so the language page is not shown to a previous install. */
    val migrated: Flow<Boolean> = migratedFlag

    /**
     * Run once per install: writes the default pre-alarm (one stop before, owner Dec 2026). An install that already
     * ran it keeps what it has.
     */
    suspend fun migrate() {
        try {
            context.dataStore.edit { p ->
                if (p[Keys.alarmDefaultV2] != true) {
                    p[Keys.alarmStopsBefore] = AppSettings().alarmStopsBefore
                    p[Keys.alarmDefaultV2] = true
                }
                // Previous installs keep Persian and skip the new language page. A fresh install has none of these keys.
                if (p[Keys.languageConfirmed] != true && previousInstall(p)) {
                    p[Keys.language] = AppLanguage.Default.tag
                    p[Keys.languageConfirmed] = true
                }
            }
            val now = current()
            AppLocale.persist(context, AppLanguage.of(now.language), now.languageConfirmed)
            if (now.languageConfirmed) AppLocale.applySystemLocales(context, AppLanguage.of(now.language))
            val override = AppLocale.systemOverride(context)
            if (now.languageConfirmed && override != null && override.tag != now.language) {
                setLanguage(override)
            }
        } finally {
            migratedFlag.value = true
        }
    }

    /** Another city is not involved: language is its own setting. */
    suspend fun setLanguage(language: AppLanguage) {
        update { it.copy(language = language.tag, languageConfirmed = true) }
        AppLocale.persist(context, language, confirmed = true)
        AppLocale.applySystemLocales(context, language)
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun city(): City = City.of(context.dataStore.data.first()[Keys.city])

    /** Another city: its stations are other ids, so the pinned stations go with the old one. */
    suspend fun setCity(city: City) = update { s ->
        if (s.city == city.id) s else s.copy(
            city = city.id,
            pinnedOrigins = emptyList(),
            pinnedDestinations = emptyList()
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        var saved = AppSettings()
        context.dataStore.edit { p ->
            val new = transform(p.toSettings())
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
            p[Keys.recentOrigins] = ir.metromax.planner.RecentOrigins.encode(new.recentOrigins)
            p[Keys.pinsDestination] = new.pinnedDestinations.take(3).joinToString(",")
            p[Keys.city] = City.of(new.city).id
            p[Keys.introDone] = new.introDone
            p[Keys.deviceLock] = new.deviceLock
            p[Keys.language] = AppLanguage.of(new.language).tag
            p[Keys.languageConfirmed] = new.languageConfirmed
        }
        AppLocale.persist(context, AppLanguage.of(saved.language), saved.languageConfirmed)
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
            recentOrigins = ir.metromax.planner.RecentOrigins.decode(this[Keys.recentOrigins].orEmpty()),
            pinnedDestinations = this[Keys.pinsDestination].orEmpty().split(',')
                .mapNotNull { it.toIntOrNull() }.take(3),
            city = City.of(this[Keys.city]).id,
            introDone = this[Keys.introDone] ?: d.introDone,
            deviceLock = this[Keys.deviceLock] ?: d.deviceLock,
            language = AppLanguage.of(this[Keys.language] ?: d.language).tag,
            languageConfirmed = this[Keys.languageConfirmed] ?: d.languageConfirmed,
        )
    }

    /**
     * True when this DataStore already holds a previous MetroMax install. [Keys.alarmDefaultV2] alone
     * is not enough: [migrate] writes it on a fresh install too.
     */
    private fun previousInstall(p: Preferences): Boolean =
        p[Keys.introDone] == true ||
            p[Keys.city] != null ||
            p[Keys.themeMode] != null ||
            p[Keys.deviceLock] != null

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
