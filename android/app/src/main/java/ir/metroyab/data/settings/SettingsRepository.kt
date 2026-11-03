package ir.metroyab.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

data class AppSettings(
    /** Seconds between two radio scans while tracking. */
    val scanIntervalSeconds: Int = 3,
    /** Record scans while tracking (always on in survey mode). */
    val recordTrips: Boolean = true,
    val arrivalHeadsUp: Boolean = true,
    val arrivalVibrate: Boolean = true,
    /** Floating banner over other apps (needs "display over other apps"). */
    val arrivalOverlay: Boolean = false,
    val alarmStopsBefore: Int = 0,
    val alarmSound: Boolean = true,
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
    val alarmVolume: Int = 100,
    val alarmVibrate: Boolean = true,
    /** No pulses or other motion (also when the phone's battery saver or "remove animations" is on). */
    val lowPower: Boolean = false,
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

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
        val oemBackground = booleanPreferencesKey("oem_background_confirmed")
        val askFeedback = booleanPreferencesKey("ask_feedback")
        val themeMode = stringPreferencesKey("theme_mode")
        val alarmSoundUri = stringPreferencesKey("alarm_sound_uri")
        val alarmVolume = intPreferencesKey("alarm_volume")
        val alarmVibrate = booleanPreferencesKey("alarm_vibrate")
        val lowPower = booleanPreferencesKey("low_power")
        val deviceId = stringPreferencesKey("device_id")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    /**
     * The pre-alarm one stop early was taken for the arrival (Ahang, Nov 2026), so the
     * default became "only at the destination"; every setting is saved on any change, so
     * older installs hold the old default and are moved once.
     */
    suspend fun migrate() {
        context.dataStore.edit { p ->
            if (p[Keys.alarmDefaultV2] != true) {
                p[Keys.alarmStopsBefore] = 0
                p[Keys.alarmDefaultV2] = true
            }
        }
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val new = transform(p.toSettings())
            p[Keys.scanInterval] = new.scanIntervalSeconds.coerceIn(1, 30)
            p[Keys.recordTrips] = new.recordTrips
            p[Keys.headsUp] = new.arrivalHeadsUp
            p[Keys.vibrate] = new.arrivalVibrate
            p[Keys.overlay] = new.arrivalOverlay
            p[Keys.alarmStopsBefore] = new.alarmStopsBefore.coerceIn(0, 3)
            p[Keys.alarmSound] = new.alarmSound
            p[Keys.oemBackground] = new.oemBackgroundConfirmed
            p[Keys.askFeedback] = new.askFeedback
            p[Keys.themeMode] = new.themeMode
            if (new.alarmSoundUri != null) p[Keys.alarmSoundUri] = new.alarmSoundUri else p.remove(Keys.alarmSoundUri)
            p[Keys.alarmVolume] = new.alarmVolume.coerceIn(10, 100)
            p[Keys.alarmVibrate] = new.alarmVibrate
            p[Keys.lowPower] = new.lowPower
        }
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            scanIntervalSeconds = this[Keys.scanInterval] ?: d.scanIntervalSeconds,
            recordTrips = this[Keys.recordTrips] ?: d.recordTrips,
            arrivalHeadsUp = this[Keys.headsUp] ?: d.arrivalHeadsUp,
            arrivalVibrate = this[Keys.vibrate] ?: d.arrivalVibrate,
            arrivalOverlay = this[Keys.overlay] ?: d.arrivalOverlay,
            alarmStopsBefore = this[Keys.alarmStopsBefore] ?: d.alarmStopsBefore,
            alarmSound = this[Keys.alarmSound] ?: d.alarmSound,
            oemBackgroundConfirmed = this[Keys.oemBackground] ?: d.oemBackgroundConfirmed,
            askFeedback = this[Keys.askFeedback] ?: d.askFeedback,
            themeMode = this[Keys.themeMode] ?: d.themeMode,
            alarmSoundUri = this[Keys.alarmSoundUri],
            alarmVolume = this[Keys.alarmVolume] ?: d.alarmVolume,
            alarmVibrate = this[Keys.alarmVibrate] ?: d.alarmVibrate,
            lowPower = this[Keys.lowPower] ?: d.lowPower,
        )
    }

    /** Random per-install id; identifies this phone's exports without any personal data. */
    suspend fun deviceId(): String {
        context.dataStore.data.first()[Keys.deviceId]?.let { return it }
        val id = UUID.randomUUID().toString().replace("-", "")
        context.dataStore.edit { p -> if (p[Keys.deviceId] == null) p[Keys.deviceId] = id }
        return context.dataStore.data.first()[Keys.deviceId]!!
    }
}
