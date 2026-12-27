package ir.metromax.planner

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import ir.metromax.data.history.FavouriteTripEntity
import ir.metromax.data.history.HistoryDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The DataStore the saved trips lived in before the user database (read once, then emptied). */
private val Context.oldFavouriteStore: DataStore<Preferences> by preferencesDataStore(
    name = "favourite_trips",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The saved trips, in the person's (encrypted) user database. */
class FavouriteTripStore(private val context: Context, private val db: () -> HistoryDatabase) {
    private val dao get() = db().userState()
    private val importing = Mutex()
    @Volatile
    private var imported = false

    val trips: Flow<List<FavouriteTrip>> =
        dao.favourites().map { rows -> rows.map(::tripOf) }.onStart { takeOver() }

    suspend fun update(change: (List<FavouriteTrip>) -> List<FavouriteTrip>) {
        takeOver()
        db().withTransaction {
            dao.replaceFavourites(
                change(dao.favouritesNow().map(::tripOf)).map(
                    ::rowOf
                )
            )
        }
    }

    /** Moves the old DataStore's trips here once; the old file is emptied only after they are written. */
    private suspend fun takeOver() {
        if (imported) return
        importing.withLock {
            if (imported) return
            val key = stringPreferencesKey("trips")
            val text = context.oldFavouriteStore.data.first()[key]
            if (text != null) {
                val old = runCatching {
                    Json { ignoreUnknownKeys = true }.decodeFromString(
                        ListSerializer(FavouriteTrip.serializer()), text
                    )
                }.getOrNull()
                if (old != null && dao.favouritesNow()
                        .isEmpty()
                ) dao.replaceFavourites(old.map(::rowOf))
                context.oldFavouriteStore.edit { it.remove(key) }
            }
            migrateLegacy()
            imported = true
        }
    }

    /** Unique retired BRT ids in saved trips become the logical station; ambiguous ids stay. */
    private suspend fun migrateLegacy() {
        val current = dao.favouritesNow().map(::tripOf)
        val migrated = current.map { trip ->
            trip.copy(
                origin = trip.origin?.let { place ->
                    place.stationId?.let { id ->
                        ir.metromax.data.reference.LegacyBrtIds.mapped(id)?.let { place.copy(stationId = it) }
                    } ?: place
                },
                destination = trip.destination.stationId?.let { id ->
                    ir.metromax.data.reference.LegacyBrtIds.mapped(id)?.let { trip.destination.copy(stationId = it) }
                } ?: trip.destination,
            )
        }
        if (migrated != current) dao.replaceFavourites(migrated.map(::rowOf))
    }

    private companion object {
        fun rowOf(t: FavouriteTrip) = FavouriteTripEntity(
            t.id, t.city, t.name, t.origin?.name, t.origin?.lat, t.origin?.lon, t.origin?.stationId,
            t.destination.name, t.destination.lat, t.destination.lon, t.destination.stationId,
            t.origin?.kind?.name, t.destination.kind.name,
        )

        fun tripOf(r: FavouriteTripEntity) = FavouriteTrip(
            r.id,
            r.city,
            r.name,
            r.originName?.let {
                SavedPlace(
                    it,
                    requireNotNull(r.originLat),
                    requireNotNull(r.originLon),
                    r.originStation,
                    kindOf(r.originKind, r.originStation),
                )
            },
            SavedPlace(
                r.destinationName, r.destinationLat, r.destinationLon, r.destinationStation,
                kindOf(r.destinationKind, r.destinationStation),
            ),
        )

        fun kindOf(raw: String?, stationId: Int?): ir.metromax.model.PlaceKind =
            raw?.let { runCatching { ir.metromax.model.PlaceKind.valueOf(it) }.getOrNull() }
                ?: if (stationId == null) ir.metromax.model.PlaceKind.POINT
                else ir.metromax.model.BrtPlatforms.inferredKind(stationId)
    }
}
