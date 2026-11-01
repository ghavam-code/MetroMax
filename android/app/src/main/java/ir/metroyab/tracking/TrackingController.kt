package ir.metroyab.tracking

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import ir.metroyab.data.journal.MarkKind
import ir.metroyab.engine.Estimate
import ir.metroyab.engine.Trip
import ir.metroyab.model.MotionReading
import ir.metroyab.model.RadioSnapshot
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
    val running: Boolean = false,
    val mode: TrackingMode = TrackingMode.TRIP,
    /** Journal session receiving the scans (null = not recording). */
    val sessionId: String? = null,
    val estimate: Estimate = Estimate.Empty,
    val snapshot: RadioSnapshot? = null,
    val motion: MotionReading = MotionReading.Unknown,
    val pressureHpa: Float? = null,
    val recordedScans: Int = 0,
    val marks: Int = 0,
    val lastMarkStationId: Int? = null,
    val alarmRinging: Boolean = false,
    val hasCellData: Boolean = true,
    val problem: TrackingProblem? = null,
)

enum class TrackingProblem { NO_LOCATION_PERMISSION, NO_CELLS }

sealed interface TrackingCommand {
    /** The user states where they are; [kind] is one of [MarkKind]. */
    data class Mark(val stationId: Int, val kind: String) : TrackingCommand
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

    fun stop() {
        context.startService(Intent(context, TrackingService::class.java).setAction(TrackingService.ACTION_STOP))
    }

    fun stopAlarm() {
        context.startService(Intent(context, TrackingService::class.java).setAction(TrackingService.ACTION_STOP_ALARM))
    }

    fun setTrip(trip: Trip?) {
        _trip.value = trip
        if (trip != null && !_state.value.running) start(TrackingMode.TRIP)
    }

    /** Ignored while not tracking, so nothing stale is replayed into the next session. */
    fun mark(stationId: Int, kind: String = MarkKind.ARRIVED) {
        if (!_state.value.running) return
        _commands.trySend(TrackingCommand.Mark(stationId, kind))
    }

    internal fun clearTrip() {
        _trip.value = null
    }

    internal fun publish(transform: (TrackingState) -> TrackingState) = _state.update(transform)
}
