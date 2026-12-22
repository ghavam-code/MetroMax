package ir.metromax.tracking

import ir.metromax.data.history.HistoryRepository
import ir.metromax.data.journal.JournalRepository
import ir.metromax.data.reference.ReferenceRepository
import ir.metromax.data.settings.SettingsRepository
import ir.metromax.online.BaseSettingsStore
import ir.metromax.radio.CellScanner
import ir.metromax.session.TripSession
import kotlinx.coroutines.CoroutineScope

/**
 * The services tracking needs, wired at the application boundary and shared across service restarts.
 * [tripSession] is a provider so building this holder does not open [AppSession] before rerouting needs it.
 */
internal class TrackingServiceDependencies(
    val controller: TrackingController,
    val journal: JournalRepository,
    val history: HistoryRepository,
    val settings: SettingsRepository,
    val reference: ReferenceRepository,
    val scanner: CellScanner,
    val baseSettings: BaseSettingsStore,
    val appScope: CoroutineScope,
    val tripSession: LazyTripSession,
    val rideClosed: () -> (String) -> Unit,
    val checkRank: suspend () -> Unit,
)

/**
 * Loads the process [TripSession] only when tracking asks. Building this object does not run [load].
 */
internal class LazyTripSession(private val load: () -> TripSession) {
    fun get(): TripSession = load()
}
