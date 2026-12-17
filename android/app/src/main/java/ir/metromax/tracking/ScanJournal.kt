package ir.metromax.tracking

import android.content.Context
import android.os.SystemClock
import android.util.Log
import ir.metromax.data.journal.EventType
import ir.metromax.data.journal.JournalRepository
import ir.metromax.engine.Estimate
import ir.metromax.model.GpsFix
import ir.metromax.model.MotionReading
import ir.metromax.model.RadioSnapshot
import ir.metromax.notify.WarningAlerts
import ir.metromax.tracking.contract.TrackingProblem
import ir.metromax.util.Permissions

/**
 * What every scan leaves behind, apart from the station itself: the scan written to the journal, the
 * ride log's notes when the location switch or the cells come and go, and the problem (if any) the
 * screen shows. Keeps the service's loop to the order of things.
 */
class ScanJournal(
    private val context: Context,
    private val journal: JournalRepository,
    private val rideLog: RideLog,
    private val warnings: WarningAlerts,
) {
    private var locationWasOn = true
    private var hadCells = true
    private var airplaneWasOn = false
    private val locationReminder = LocationReminder()

    /**
     * Is the phone's location switch on? A change is logged; while it stays off the person is reminded to turn it on
     * ([LocationReminder] decides when). Checked on every scan, so it needs no timer of its own.
     */
    fun locationOn(): Boolean {
        val on = Permissions.isLocationEnabled(context)
        if (locationWasOn != on) {
            // Keep running either way; cells come back by themselves once location is on again.
            if (on) warnings.cancel()
            rideLog.log(if (on) EventType.LOCATION_ON else EventType.LOCATION_OFF)
            locationWasOn = on
        }
        if (locationReminder.onScan(on, SystemClock.elapsedRealtime())) warnings.locationOff()
        return on
    }

    /** Logs the moment the cells disappear and the moment they are back. */
    fun noteCells(snapshot: RadioSnapshot) {
        val hasCells = snapshot.cells.isNotEmpty()
        if (hasCells != hadCells) {
            rideLog.log(if (hasCells) EventType.CELLS_BACK else EventType.NO_CELLS)
            hadCells = hasCells
        }
    }

    /** Writes the scan to the running session; false when there is none or the write failed. */
    suspend fun record(
        snapshot: RadioSnapshot,
        reading: MotionReading,
        pressureHpa: Float?,
        estimate: Estimate,
        fix: GpsFix?,
        decision: ir.metromax.engine.detection.DetectionDecision? = null,
        bus: Boolean = false,
        problem: TrackingProblem? = null,
    ): Boolean {
        val session = rideLog.sessionId ?: return false
        rideLog.observe(snapshot, estimate)
        return runCatching {
            val diagnostic = decision?.let {
                val screen = context.getSystemService(android.os.PowerManager::class.java).isInteractive
                val detail = DetectionJournal.detail(decision, snapshot, fix, screen, bus, problem?.name)
                ir.metromax.data.journal.EventEntity(
                    sessionId = session, type = DetectionJournal.TYPE, stationId = decision.station,
                    detail = detail, t = snapshot.timeMillis
                )
            }
            journal.record(
                session,
                snapshot,
                reading,
                pressureHpa,
                estimate,
                fix,
                diagnostic
            )
        }
            .onFailure { Log.e(TAG, "journal write failed", it) }
            .isSuccess
    }

    /**
     * What keeps the app from seeing the network now, for the banner on the screen. Airplane mode is told apart from
     * a place with no signal (the switch itself is read): only the switch is warned about, once each time it goes on;
     * no signal in a tunnel is normal and shows nothing to the user (NO_CELLS is for the record only).
     */
    fun problem(locationOn: Boolean, snapshot: RadioSnapshot): TrackingProblem? {
        val airplane = Permissions.isAirplaneMode(context)
        if (airplane != airplaneWasOn) {
            if (airplane) warnings.airplane() else warnings.cancel()
            airplaneWasOn = airplane
        }
        return when {
            !Permissions.hasLocation(context) -> TrackingProblem.NO_LOCATION_PERMISSION
            !locationOn -> TrackingProblem.LOCATION_OFF
            airplane -> TrackingProblem.AIRPLANE
            snapshot.cells.isEmpty() -> TrackingProblem.NO_CELLS
            else -> null
        }
    }

    private companion object {
        const val TAG = "ScanJournal"
    }
}
