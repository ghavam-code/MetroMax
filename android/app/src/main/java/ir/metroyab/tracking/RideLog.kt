package ir.metroyab.tracking

import android.util.Log
import ir.metroyab.BuildConfig
import ir.metroyab.data.journal.EventType
import ir.metroyab.data.journal.JournalRepository
import ir.metroyab.data.journal.SessionMode
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.tracking.contract.TrackingMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The journal session of the running tracking: opens it (a survey while data is collected, else a
 * trip), closes it, and appends events to it. Nothing is written without a session (the user may
 * have turned recording off), and writing never blocks the scan loop.
 */
class RideLog(
    private val journal: JournalRepository,
    private val scope: CoroutineScope,
    private val settings: () -> AppSettings,
    /** A session was closed: the development version sends it online (see UploadWorker). */
    private val ended: () -> Unit = {},
) {
    /** The session receiving the scans; null = not recording. */
    var sessionId: String? = null
        private set

    /** The session's mode (the mode it was opened in). */
    var mode: TrackingMode = TrackingMode.TRIP

    suspend fun openIfNeeded() {
        // Only the development version keeps anything on the phone (and sends it online afterwards).
        val record = BuildConfig.DATA_COLLECTION && (mode == TrackingMode.SURVEY || settings().recordTrips)
        if (!record || sessionId != null) return
        sessionId = journal.startSession(if (mode == TrackingMode.SURVEY) SessionMode.SURVEY else SessionMode.TRIP)
    }

    /** Closes the session because the mode changed (a new one opens for the new mode). */
    suspend fun closeForModeSwitch() {
        val sid = sessionId ?: return
        sessionId = null
        journal.event(sid, EventType.STOP, detail = "mode_switch")
        journal.endSession(sid)
        ended()
    }

    /** Ends the session when the service ends; the writing is finished in the background. */
    fun end() {
        val sid = sessionId ?: return
        sessionId = null
        scope.launch {
            journal.event(sid, EventType.STOP)
            journal.endSession(sid)
            ended()
        }
    }

    /** Appends to the session's event log (no-op when not recording). */
    fun log(type: String, stationId: Int? = null, lineId: String? = null, value: Double? = null, detail: String? = null) {
        val sid = sessionId ?: return
        val now = System.currentTimeMillis()
        scope.launch {
            runCatching { journal.event(sid, type, stationId, lineId, value, detail, now) }
                .onFailure { Log.e("RideLog", "event log failed", it) }
        }
    }
}
