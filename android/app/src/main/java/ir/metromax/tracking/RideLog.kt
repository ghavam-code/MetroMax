package ir.metromax.tracking

import android.util.Log
import ir.metromax.BuildConfig
import ir.metromax.data.journal.EventType
import ir.metromax.data.journal.JournalRepository
import ir.metromax.data.journal.SessionMode
import ir.metromax.data.settings.AppSettings
import ir.metromax.engine.Estimate
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.ServingKey
import ir.metromax.tracking.contract.TrackingMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The journal session of the running tracking: opens it (a survey while data is collected, else a
 * trip), closes it, and appends events to it. Nothing is written without a session (the user may
 * have turned recording off), and writing never blocks the scan loop.
 */
class RideLog(
    private val journal: JournalRepository,
    private val scope: CoroutineScope,
    private val settings: () -> AppSettings,
    /** The outing ended: the admin edition writes one file and sends it (see UploadWorker). */
    private val ended: () -> Unit = {},
) {
    /** The session receiving the scans; null = not recording. */
    var sessionId: String? = null
        private set

    /** The session's mode (the mode it was opened in). */
    var mode: TrackingMode = TrackingMode.TRIP

    private var origin: Int? = null
    private val reached = mutableListOf<TripArrival>()
    private val cells = mutableSetOf<Any>()
    private var outcome = TripOutcome.UNFINISHED
    private var tripSession = false

    fun observe(snapshot: RadioSnapshot, estimate: Estimate) {
        if (sessionId == null || !tripSession) return
        snapshot.cells.forEach { cell ->
            val key =
                cell.cid?.let { ServingKey(cell.mcc, cell.mnc, cell.rat, it) } ?: cell.neighborKey
            if (key != null) cells.add(key)
        }
        if (origin == null && estimate.stationId != null) {
            origin = estimate.stationId
            log(EventType.TRIP_START, origin, estimate.lineId)
        }
    }

    fun reached(stationId: Int, lineId: String?) {
        if (sessionId == null || !tripSession) return
        if (origin == null) {
            origin = stationId
            log(EventType.TRIP_START, stationId, lineId)
        }
        reached.add(TripArrival(stationId, System.currentTimeMillis()))
    }

    private fun summary(): String? =
        if (tripSession) tripSummaryJson(origin, reached, outcome, cells.size) else null

    suspend fun openIfNeeded() {
        // Only the admin edition keeps anything on the phone (and sends it online afterwards).
        val record =
            BuildConfig.ADMIN_EDITION && (mode == TrackingMode.SURVEY || settings().recordTrips)
        if (!record || sessionId != null) return
        origin = null
        reached.clear()
        cells.clear()
        outcome = TripOutcome.UNFINISHED
        tripSession = mode == TrackingMode.TRIP
        sessionId = withContext(Dispatchers.IO) {
            journal.startSession(if (mode == TrackingMode.SURVEY) SessionMode.SURVEY else SessionMode.TRIP)
        }
    }

    /** Closes the session because the mode changed (a new one opens for the new mode). The file waits until the outing ends. */
    suspend fun closeForModeSwitch() {
        val sid = sessionId ?: return
        val summary = summary()
        sessionId = null
        withContext(Dispatchers.IO) {
            if (summary != null) journal.event(sid, EventType.TRIP_SUMMARY, detail = summary)
            journal.event(sid, EventType.STOP, detail = "mode_switch")
            journal.endSession(sid)
        }
    }

    /** Ends the session when the service ends; the writing is finished in the background. */
    fun end() {
        val sid = sessionId
        val summary = summary()
        sessionId = null
        journal.holdOuting()
        scope.launch(Dispatchers.IO) {
            try {
                if (sid != null) {
                    if (summary != null) journal.event(sid, EventType.TRIP_SUMMARY, detail = summary)
                    journal.event(sid, EventType.STOP)
                    journal.endSession(sid)
                }
            } finally {
                journal.releaseOuting()
                ended()
            }
        }
    }

    /** Appends to the session's event log (no-op when not recording). */
    fun log(
        type: String,
        stationId: Int? = null,
        lineId: String? = null,
        value: Double? = null,
        detail: String? = null
    ) {
        val sid = sessionId ?: return
        if (tripSession) {
            if (type == EventType.DESTINATION) outcome = TripOutcome.ARRIVED_DESTINATION
            if (type == EventType.GOT_OFF_EARLY && outcome != TripOutcome.ARRIVED_DESTINATION)
                outcome = TripOutcome.GOT_OFF_EARLY
        }
        val now = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            runCatching { journal.event(sid, type, stationId, lineId, value, detail, now) }
                .onFailure { Log.e("RideLog", "event log failed", it) }
        }
    }
}
