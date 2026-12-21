package ir.metromax.missions

import ir.metromax.online.CollectionRestore
import ir.metromax.online.RestoredMission
import ir.metromax.profile.Access
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The one place the app reports "this happened" to the missions: a chat message, a right answer, a payment.
 * The caller does not know which missions exist; the engine decides. A failure here never reaches the caller.
 */
class MissionTracker(
    private val scope: CoroutineScope,
    private val store: MissionStore,
    /** The role of the person now (missions count only what their role may do). */
    private val level: () -> Access,
    /** Progress changed: the server copy is updated on the next sync. */
    private val changed: () -> Unit = {},
) {
    val state = store.state

    fun record(kind: MissionKind, eventId: String) {
        val role = level()
        scope.launch {
            runCatching {
                store.update { s ->
                    MissionEngine.record(
                        s,
                        kind,
                        eventId,
                        role,
                        System.currentTimeMillis()
                    ) to Unit
                }
                changed()
            }
        }
    }

    /** Claims [def]; returns its points, or 0 when it is not finished (or already claimed). */
    suspend fun claim(def: MissionDef): Int {
        val role = level()
        return runCatching {
            store.update { s ->
                val claimed = MissionEngine.claim(s, def, role, System.currentTimeMillis())
                (claimed?.first ?: s) to (claimed?.second ?: 0)
            }
        }.getOrDefault(0).also { if (it > 0) changed() }
    }

    /** After a new install, the server's current-period progress is merged into the phone. */
    suspend fun restore(rows: List<RestoredMission>) {
        if (rows.isEmpty()) return
        store.update { s -> s.copy(progress = CollectionRestore.missions(s.progress, rows)) to Unit }
    }
}
