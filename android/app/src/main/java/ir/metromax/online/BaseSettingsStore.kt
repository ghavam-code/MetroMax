package ir.metromax.online

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The server's settings kept on the phone (reference data, docs/DATABASE_DESIGN.md §10): read at start from the copy,
 * fetched again when a day has passed. Offline, the last copy (or the app's defaults) holds.
 */
class BaseSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(BaseSettings.parse(prefs.getString(KEY_ROWS, null) ?: "[]"))
    val settings: StateFlow<BaseSettings> = _settings.asStateFlow()

    /** Fetches the rows when [force] or a day has passed since the last fetch; true when they were fetched. */
    suspend fun refresh(force: Boolean = false, now: Long = System.currentTimeMillis()): Boolean {
        if (!force && now - prefs.getLong(KEY_FETCHED, 0) < DAY_MS) return false
        val text = OnlineDatabase.select("base_setting", "select=name,int_value,text_value") { it.bufferedReader().readText() } ?: return false
        prefs.edit().putString(KEY_ROWS, text).putLong(KEY_FETCHED, now).apply()
        _settings.value = BaseSettings.parse(text)
        return true
    }

    private companion object {
        const val PREFS = "base_settings"
        const val KEY_ROWS = "rows"
        const val KEY_FETCHED = "fetched_at"
        const val DAY_MS = 24 * 3600 * 1000L
    }
}
