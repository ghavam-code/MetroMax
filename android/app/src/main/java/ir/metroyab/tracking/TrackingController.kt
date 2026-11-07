package ir.metroyab.tracking

import ir.metroyab.BuildExpiry
import ir.metroyab.model.GpsFix
import ir.metroyab.model.TransitMode
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import ir.metroyab.data.journal.MarkKind
import ir.metroyab.engine.Estimate
import ir.metroyab.engine.Trip
import ir.metroyab.model.MotionReading
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.schedule.ScheduleInfo
import ir.metroyab.sensors.WalkReading
import ir.metroyab.util.Permissions
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

enum class TrackingMode { TRIP, SURVEY }

/** Live state published by [TrackingService] and observed by the UI. */
data class TrackingState(
    /** The service is alive: station tracking, data collection, or both. */
    val running: Boolean = false,
    /** Station tracking (announcements, alarm, trip) is on - independent of [surveyOn]. */
    val trackingOn: Boolean = false,
    /** Data collection (marks, recording) is on - independent of [trackingOn]. */
    val surveyOn: Boolean = false,
    /** What the live notification shows: the tracking, else the data collection. */
    val mode: TrackingMode = TrackingMode.TRIP,
    /** Journal session receiving the scans (null = not recording). */
    val sessionId: String? = null,
    val estimate: Estimate = Estimate.Empty,
    val snapshot: RadioSnapshot? = null,
    /** Train standing/moving, from the radio (never the accelerometer); level = walking cadence. */
    val motion: MotionReading = MotionReading.Unknown,
    /** The user walking (getting on, changing lines, getting off). */
    val walk: WalkReading = WalkReading.None,
    val pressureHpa: Float? = null,
    val recordedScans: Int = 0,
    val marks: Int = 0,
    val lastMarkStationId: Int? = null,
    val alarmRinging: Boolean = false,
    /** How often Android froze the scans this session (screen off / battery manager). */
    val stalls: Int = 0,
    val pendingFeedback: FeedbackRequest? = null,
    /** Timetable view of the moment (train, ETAs, departures); null without a timetable. */
    val schedule: ScheduleInfo? = null,
    val hasCellData: Boolean = true,
    val problem: TrackingProblem? = null,
    /** Stations the train seems to have passed without stopping this session (newest last). */
    val passedStationIds: List<Int> = emptyList(),
    /** Notes the user wrote during this session. */
    val notes: Int = 0,
    /** Metro or BRT, chosen by [ModeArbiter]. */
    val transit: TransitMode = TransitMode.METRO,
    /** The receiver is on (BRT, or out of reach of the metro's cells). */
    val gpsOn: Boolean = false,
    /** The latest GPS fix while the receiver is on. */
    val gps: GpsFix? = null,
    /** The BRT stop the GPS fix is within [BRT_SNAP_M] m of (the pulsing dot of the map), and how far. */
    val brtStopId: Int? = null,
    val brtStopDistanceM: Int? = null,
)

enum class TrackingProblem { NO_LOCATION_PERMISSION, LOCATION_OFF, NO_CELLS }

/** A detected station the user is asked to confirm. */
data class FeedbackRequest(val stationId: Int, val lineId: String?, val askedAt: Long)

sealed interface TrackingCommand {
    /** Answer to a [FeedbackRequest]; [correctedStationId] = where the user really is (optional). */
    data class Feedback(val stationId: Int, val correct: Boolean, val correctedStationId: Int? = null) : TrackingCommand

    /** The line the user is collecting data on (a bus line wants the satellite receiver on). */
    data class SurveyLine(val lineId: String?) : TrackingCommand

    /** The user states where they are; [kind] is one of [MarkKind]. */
    data class Mark(val stationId: Int, val kind: String, val lineId: String? = null) : TrackingCommand

    /** Free text (or a quick tag) the user reports during the ride; logged with time and place. */
    data class Note(val text: String) : TrackingCommand

    /** A chat message the user sent; logged with the ride like a note. */
    data class Chat(val text: String, val roomId: String) : TrackingCommand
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
    private val _commands = Channel<TrackingCommand>(capacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val commands: Flow<TrackingCommand> = _commands.receiveAsFlow()

    fun start(mode: TrackingMode) {
        if (BuildExpiry.expired(context)) return   // trial over: only the update screen is left
        // Without location the service cannot become a foreground service, and Android
        // kills an app whose startForegroundService() is not followed by startForeground().
        if (!Permissions.hasLocation(context)) {
            _state.update { it.copy(problem = TrackingProblem.NO_LOCATION_PERMISSION) }
            return
        }
        val intent = Intent(context, TrackingService::class.java)
            .setAction(TrackingService.ACTION_START)
            .putExtra(TrackingService.EXTRA_MODE, mode.name)
        ContextCompat.startForegroundService(context, intent)
    }

    /**
     * Stops [feature] only (tracking or data collection - each has its own switch); the service
     * ends when neither is left. Without [feature]: everything.
     */
    fun stop(feature: TrackingMode? = null) {
        val intent = Intent(context, TrackingService::class.java).setAction(TrackingService.ACTION_STOP)
        feature?.let { intent.putExtra(TrackingService.EXTRA_MODE, it.name) }
        context.startService(intent)
    }

    /** Tells the service which line data is collected on. */
    fun surveyLine(lineId: String?) {
        if (!_state.value.surveyOn) return
        _commands.trySend(TrackingCommand.SurveyLine(lineId))
    }

    fun stopAlarm() {
        context.startService(Intent(context, TrackingService::class.java).setAction(TrackingService.ACTION_STOP_ALARM))
    }

    fun setTrip(trip: Trip?) {
        _trip.value = trip
        if (trip != null && !_state.value.trackingOn) start(TrackingMode.TRIP)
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

    fun chat(text: String, roomId: String) {
        if (!_state.value.running || text.isBlank()) return
        _commands.trySend(TrackingCommand.Chat(text.trim(), roomId))
    }

    companion object {
        const val NOTE_GAP_MS = 30_000L
    }

    internal fun clearTrip() {
        _trip.value = null
    }

    internal fun publish(transform: (TrackingState) -> TrackingState) = _state.update(transform)
}

/** A GPS fix within this many metres of a BRT stop shows as a pulsing dot on that stop. */
const val BRT_SNAP_M = 200.0
