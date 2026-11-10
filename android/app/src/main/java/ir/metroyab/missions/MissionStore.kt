package ir.metroyab.missions

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.missionStore: DataStore<Preferences> by preferencesDataStore(
    name = "missions", corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The missions' progress, kept as one small JSON value; a damaged value is read as "no progress". */
class MissionStore(private val context: Context) {
    private val key = stringPreferencesKey("state")
    private val json = Json { ignoreUnknownKeys = true }

    val state: Flow<MissionState> = context.missionStore.data.map { p -> decode(p[key]) }

    /** Applies [change] to the stored state, atomically. Returns what it returned. */
    suspend fun <T> update(change: (MissionState) -> Pair<MissionState, T>): T {
        var result: T? = null
        context.missionStore.edit { p ->
            val (next, value) = change(decode(p[key]))
            p[key] = json.encodeToString(MissionState.serializer(), next)
            result = value
        }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun decode(text: String?): MissionState =
        text?.let { runCatching { json.decodeFromString(MissionState.serializer(), it) }.getOrNull() } ?: MissionState()
}
