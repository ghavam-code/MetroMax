package ir.metromax.tracking

import ir.metromax.data.history.HistoryRepository
import ir.metromax.data.journal.JournalRepository
import ir.metromax.data.reference.ReferenceRepository
import ir.metromax.data.settings.SettingsRepository
import ir.metromax.online.BaseSettingsStore
import ir.metromax.radio.CellScanner
import ir.metromax.session.TripSession
import kotlinx.coroutines.CoroutineScope

/** The services tracking needs, wired at the application boundary and shared across service restarts. */
internal class TrackingServiceDependencies(
    val controller: TrackingController,
    val journal: JournalRepository,
    val history: HistoryRepository,
    val settings: SettingsRepository,
    val reference: ReferenceRepository,
    val scanner: CellScanner,
    val baseSettings: BaseSettingsStore,
    val appScope: CoroutineScope,
    val tripSession: TripSession,
    val rideClosed: () -> (String) -> Unit,
    val checkRank: suspend () -> Unit,
)
