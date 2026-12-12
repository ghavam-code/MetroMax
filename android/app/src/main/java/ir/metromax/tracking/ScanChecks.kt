package ir.metromax.tracking

import android.os.SystemClock
import android.util.Log
import ir.metromax.data.journal.EventType
import ir.metromax.data.settings.SettingsRepository
import ir.metromax.engine.Estimate
import ir.metromax.notify.WarningAlerts
import ir.metromax.sensors.WalkReading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The small checks made around every scan that are not about the station: the loop was frozen by the
 * phone ([StallWatch]), the person got off early ([WalkWatcher]), a question went unanswered. Each
 * logs, warns and updates the state itself; the service only calls them in order.
 */
class ScanChecks(
    private val host: RideHost,
    private val controller: TrackingController,
    private val rideLog: RideLog,
    private val warnings: WarningAlerts,
    private val settingsStore: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val walking = WalkWatcher()
    private val stalls = StallWatch()

    /** The ride ended or tracking was switched off. */
    fun reset() = walking.reset()

    /** Walking started or stopped; walking at a station that is neither the destination nor the line change is warned about. */
    fun walking(estimate: Estimate, steps: WalkReading) {
        val verdict =
            walking.onScan(estimate, steps, host.reference?.network, SystemClock.elapsedRealtime())
        verdict.walkingChanged?.let { started ->
            rideLog.log(
                if (started) EventType.WALK_START else EventType.WALK_STOP,
                estimate.stationId,
                estimate.lineId,
                steps.cadence.toDouble(),
                "source=${steps.source}"
            )
        }
        val here = verdict.gotOffEarlyAt?.takeIf { host.tripOn } ?: return
        val trip = estimate.trip ?: return
        val network = host.reference?.network ?: return
        rideLog.log(
            EventType.GOT_OFF_EARLY,
            here,
            estimate.lineId,
            detail = "destination=${trip.trip.destinationId} left=${trip.stopsLeft}"
        )
        warnings.gotOffEarly(network, here, trip.trip.destinationId, trip.stopsLeft)
    }

    /** Android froze the app (see [StallWatch]): logged, warned once per session. */
    fun stall() {
        val settings = host.settings
        val stall =
            stalls.onScan(SystemClock.elapsedRealtime(), settings.scanIntervalSeconds * 1000L)
                ?: return
        Log.w(TAG, "scan loop stalled for ${stall.gapMs / 1000} s")
        rideLog.log(EventType.STALL, value = stall.gapMs / 1000.0)
        controller.publish { it.copy(stalls = it.stalls + 1) }
        // Frozen despite the user's "done": that setting evidently did not take effect.
        if (settings.oemBackgroundConfirmed) {
            scope.launch { settingsStore.update { it.copy(oemBackgroundConfirmed = false) } }
        }
        if (stall.firstInSession) warnings.scanStalled(stall.gapMs / 1000)
    }

    /** An unanswered question expires so it does not linger to the next station. */
    fun expireFeedback() {
        val pending = controller.state.value.pendingFeedback ?: return
        if (System.currentTimeMillis() - pending.askedAt < FEEDBACK_TIMEOUT_MS) return
        rideLog.log(EventType.FEEDBACK_TIMEOUT, pending.stationId, pending.lineId)
        controller.publish { it.copy(pendingFeedback = null) }
    }

    private companion object {
        const val TAG = "ScanChecks"
        const val FEEDBACK_TIMEOUT_MS = 3 * 60_000L
    }
}
