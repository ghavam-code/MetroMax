package ir.metromax.planner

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
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.favouriteStore: DataStore<Preferences> by preferencesDataStore(
    name = "favourite_trips", corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The saved trips on this phone, as one small JSON value; a damaged value is read as none. */
class FavouriteTripStore(private val context: Context) {
    private val key = stringPreferencesKey("trips")
    private val json = Json { ignoreUnknownKeys = true }
    private val list = ListSerializer(FavouriteTrip.serializer())

    val trips: Flow<List<FavouriteTrip>> = context.favouriteStore.data.map { decode(it[key]) }

    suspend fun update(change: (List<FavouriteTrip>) -> List<FavouriteTrip>) {
        context.favouriteStore.edit { p -> p[key] = json.encodeToString(list, change(decode(p[key]))) }
    }

    private fun decode(text: String?): List<FavouriteTrip> =
        text?.let { runCatching { json.decodeFromString(list, it) }.getOrNull() }.orEmpty()
}
