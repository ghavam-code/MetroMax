package ir.metromax.tracking

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import ir.metromax.BuildExpiry
import ir.metromax.data.journal.MarkKind
import ir.metromax.notify.Haptics
import ir.metromax.engine.Trip
import ir.metromax.tracking.contract.FeedbackRequest
import ir.metromax.tracking.contract.MissedStops
import ir.metromax.tracking.contract.TrackingActions
import ir.metromax.tracking.contract.TrackingMode
import ir.metromax.tracking.contract.TrackingProblem
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.update.Integrity
import ir.metromax.util.Permissions
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

sealed interface TrackingCommand {
    /** Answer to a [FeedbackRequest]; [correctedStationId] = where the user really is (optional). */
    data class Feedback(
        val stationId: Int,
        val correct: Boolean,
        val correctedStationId: Int? = null
    ) : TrackingCommand

    /** The line the user is collecting data on (a bus line wants the satellite receiver on). */
    data class SurveyLine(val lineId: String?) : TrackingCommand

    /** The user states where they are; [kind] is one of [MarkKind]. */
    data class Mark(val stationId: Int, val kind: String, val lineId: String? = null) :
        TrackingCommand

    /** Free text (or a quick tag) the user reports during the ride; logged with time and place. */
    data class Note(val text: String) : TrackingCommand

}

/**
 * The single entry point the UI uses to control tracking. The service does the work;
 * this class only carries intents, commands and state between the two.
 */
class TrackingController(private val context: Context) {
    private val _state = MutableStateFlow(TrackingState())
    val state: StateFlow<TrackingState> = _state.asStateFlow()

    private val _trip = MutableStateFlow<Trip?>(null)
    val trip: StateFlow<Trip?> = _trip.asStateFlow()

    // A channel (not a SharedFlow) so commands sent while the service is still starting
    // are buffered until it collects them.
    private val _commands =
        Channel<TrackingCommand>(capacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val commands: Flow<TrackingCommand> = _commands.receiveAsFlow()

    fun start(mode: TrackingMode) {
        if (BuildExpiry.expired(context) || !Integrity.genuine(context)) return   // version over, or not the published app
        // Without location the service cannot become a foreground service, and Android
        // kills an app whose startForegroundService() is not followed by startForeground().
        if (!Permissions.hasLocation(context)) {
            _state.update { it.copy(problem = TrackingProblem.NO_LOCATION_PERMISSION) }
            return
        }
        val intent = Intent(context, TrackingService::class.java)
            .setAction(TrackingActions.ACTION_START)
            .putExtra(TrackingActions.EXTRA_MODE, mode.name)
        ContextCompat.startForegroundService(context, intent)
    }

    /**
     * Stops [feature] only (tracking or data collection - each has its own switch); the service
     * ends when neither is left. Without [feature]: everything.
     */
    fun stop(feature: TrackingMode? = null) {
        val intent =
            Intent(context, TrackingService::class.java).setAction(TrackingActions.ACTION_STOP)
        feature?.let { intent.putExtra(TrackingActions.EXTRA_MODE, it.name) }
        context.startService(intent)
    }

    /** Tells the service which line data is collected on. */
    fun surveyLine(lineId: String?) {
        if (!_state.value.surveyOn) return
        _commands.trySend(TrackingCommand.SurveyLine(lineId))
    }

    fun stopAlarm() {
        // Cancel on the UI path immediately: the service intent can arrive a moment later.
        Haptics.cancel(context)
        context.startService(
            Intent(
                context,
                TrackingService::class.java
            ).setAction(TrackingActions.ACTION_STOP_ALARM)
        )
    }

    /** Answer to [MissedStops]: plan the way again from here, or not. */
    fun answerMissed(reroute: Boolean) {
        context.startService(
            Intent(
                context,
                TrackingService::class.java
            ).setAction(TrackingActions.ACTION_MISSED_ANSWER)
                .putExtra(TrackingActions.EXTRA_REROUTE, reroute),
        )
    }

    fun setTrip(trip: Trip?) {
        _trip.value = trip
        if (trip == null) guidedTrip = null
        if (trip != null && !_state.value.trackingOn) start(TrackingMode.TRIP)
    }

    /** One boarding notice per trip instance, including after the tracking service is rebuilt. */
    fun takeGuide(trip: Trip): Boolean {
        if (guidedTrip === trip) return false
        guidedTrip = trip
        return true
    }

    /** Ignored while not tracking, so nothing stale is replayed into the next session. */
    fun mark(stationId: Int, kind: String = MarkKind.ARRIVED, lineId: String? = null) {
        if (!_state.value.running) return
        _commands.trySend(TrackingCommand.Mark(stationId, kind, lineId))
    }

    fun feedback(stationId: Int, correct: Boolean, correctedStationId: Int? = null) {
        if (!_state.value.running) return
        _commands.trySend(TrackingCommand.Feedback(stationId, correct, correctedStationId))
    }

    private var lastNoteAt = 0L
    private var guidedTrip: Trip? = null

    /** Seconds until the next note may be sent (one every [NOTE_GAP_MS], against spam). */
    fun noteWaitSeconds(now: Long = System.currentTimeMillis()): Int =
        ((lastNoteAt + NOTE_GAP_MS - now + 999) / 1000).toInt().coerceAtLeast(0)

    /** False when ignored: not tracking, empty, or sooner than 30 s after the last note. */
    fun note(text: String): Boolean {
        if (!_state.value.running || text.isBlank() || noteWaitSeconds() > 0) return false
        lastNoteAt = System.currentTimeMillis()
        _commands.trySend(TrackingCommand.Note(text.trim()))
        return true
    }

    companion object {
        const val NOTE_GAP_MS = 30_000L
    }

    internal fun clearTrip() {
        _trip.value = null
        guidedTrip = null
    }

    internal fun publish(transform: (TrackingState) -> TrackingState) = _state.update(transform)
}

/** A GPS fix within this many metres of a BRT stop shows as a pulsing dot on that stop. */
const val BRT_SNAP_M = 200.0
