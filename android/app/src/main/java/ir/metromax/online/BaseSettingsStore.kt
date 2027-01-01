package ir.metromax.online

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import kotlin.Boolean
import kotlin.String
import kotlin.apply

/**
 * The server's settings kept on the phone (reference data, docs/DATABASE_DESIGN.md §10): read at start from the copy,
 * fetched again after an hour. Offline, the last copy (or the app's defaults) holds.
 */
class BaseSettingsStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _settings =
        MutableStateFlow(BaseSettings.parse(prefs.getString(KEY_ROWS, null) ?: "[]"))
    val settings: StateFlow<BaseSettings> = _settings.asStateFlow()

    private val lock = Mutex()

    /** Serializes concurrent triggers. A fresh copy or a completed fetch satisfies this request. */
    suspend fun refresh(): Boolean {
        val ok = refreshSettings()
        if (ok && ir.metromax.update.UpdatePolicy.enabled) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            (app as? ir.metromax.MetroApp)?.updates?.refreshed()
        }
        return ok
    }

    private suspend fun refreshSettings(): Boolean = lock.withLock {
        if (!SettingsFreshness.due(
                prefs.getLong(KEY_FETCHED, 0),
                System.currentTimeMillis()
            )
        ) return true
        val text = try {
            val result = ServerApi.call("app_settings_snapshot", JsonObject(emptyMap()))
            (result as? ServerResult.Ok)?.value?.toString()
        } catch (error: IOException) {
            Log.w("BaseSettings", "Settings download interrupted", error)
            null
        } ?: return false
        val parsed = BaseSettings.decoded(text) ?: return false
        if (!parsed.completeSnapshot()) return false
        prefs.edit().putString(KEY_ROWS, text).putLong(KEY_FETCHED, System.currentTimeMillis())
            .apply()
        _settings.value = parsed
        return true
    }

    /** Claims today's reminder on the device so reopening the app does not repeat it. */
    @Synchronized
    fun claimReminder(installed: String, minimum: String?, day: String): Boolean {
        if (!VersionReminder.below(installed, minimum) || prefs.getString(
                KEY_REMINDER,
                null
            ) == day
        ) return false
        return prefs.edit().putString(KEY_REMINDER, day).commit()
    }

    private companion object {
        const val PREFS = "base_settings"
        const val KEY_REMINDER = "last_update_reminder_day"
        const val KEY_ROWS = "rows"
        const val KEY_FETCHED = "fetched_at"
    }
}
