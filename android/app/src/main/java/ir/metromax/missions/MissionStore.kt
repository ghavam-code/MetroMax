package ir.metromax.missions

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import ir.metromax.data.history.HistoryDatabase
import ir.metromax.data.history.MissionProgressEntity
import ir.metromax.data.history.MissionSeenEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/** The DataStore the missions lived in before the user database (read once, then emptied). */
private val Context.oldMissionStore: DataStore<Preferences> by preferencesDataStore(
    name = "missions", corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The missions' progress, in the person's (encrypted) user database; every change is one transaction. */
class MissionStore(private val context: Context, private val db: () -> HistoryDatabase) {
    private val dao get() = db().userState()
    private val importing = Mutex()
    @Volatile
    private var imported = false

    val state: Flow<MissionState> =
        combine(dao.progress(), dao.seen()) { progress, seen -> stateOf(progress, seen) }
            .onStart { takeOver() }

    /** Applies [change] to the stored state, atomically. Returns what it returned. */
    suspend fun <T> update(change: (MissionState) -> Pair<MissionState, T>): T {
        takeOver()
        return db().withTransaction {
            val (next, value) = change(stateOf(dao.progressNow(), dao.seenNow()))
            write(next)
            value
        }
    }

    private suspend fun write(state: MissionState) = dao.replaceMissions(
        state.progress.map { (id, p) ->
            MissionProgressEntity(
                id,
                p.periodKey,
                p.count,
                p.claimed
            )
        },
        state.seen.mapIndexed { i, e -> MissionSeenEntity(i, e) },
    )

    /** Moves the old DataStore's progress here once; the old file is emptied only after it is written. */
    private suspend fun takeOver() {
        if (imported) return
        importing.withLock {
            if (imported) return
            val key = stringPreferencesKey("state")
            val text = context.oldMissionStore.data.first()[key]
            if (text != null) {
                val old = runCatching {
                    Json {
                        ignoreUnknownKeys = true
                    }.decodeFromString(MissionState.serializer(), text)
                }.getOrNull()
                if (old != null && dao.progressNow().isEmpty()) write(old)
                context.oldMissionStore.edit { it.remove(key) }
            }
            imported = true
        }
    }

    private fun stateOf(progress: List<MissionProgressEntity>, seen: List<MissionSeenEntity>) =
        MissionState(
            progress = progress.associate {
                it.missionId to MissionProgress(
                    it.periodKey,
                    it.count,
                    it.claimed
                )
            },
            seen = seen.map { it.eventId },
        )
}
