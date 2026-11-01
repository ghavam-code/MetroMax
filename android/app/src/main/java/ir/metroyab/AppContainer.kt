package ir.metroyab

import android.content.Context
import ir.metroyab.data.journal.JournalDatabase
import ir.metroyab.data.journal.JournalRepository
import ir.metroyab.data.reference.ReferenceDatabase
import ir.metroyab.data.reference.ReferenceRepository
import ir.metroyab.data.settings.SettingsRepository
import ir.metroyab.radio.CellScanner
import ir.metroyab.tracking.TrackingController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency injection: one instance of every long-lived object.
 * Swap an implementation here (e.g. a fake scanner) without touching its users.
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    /** For work that must outlive a screen or the service (e.g. closing a session). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val referenceDb by lazy { ReferenceDatabase.open(app) }
    private val journalDb by lazy { JournalDatabase.open(app) }

    val reference = ReferenceRepository { referenceDb }
    val journal by lazy { JournalRepository(journalDb.dao()) }
    val settings = SettingsRepository(app)
    val scanner = CellScanner(app)
    val tracking = TrackingController(app)
}
