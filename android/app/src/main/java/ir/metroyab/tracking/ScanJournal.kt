package ir.metroyab.tracking

import android.content.Context
import android.util.Log
import ir.metroyab.data.journal.EventType
import ir.metroyab.data.journal.JournalRepository
import ir.metroyab.engine.Estimate
import ir.metroyab.model.GpsFix
import ir.metroyab.model.MotionReading
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.notify.WarningAlerts
import ir.metroyab.tracking.contract.TrackingProblem
import ir.metroyab.util.Permissions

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

    /** Is the phone's location switch on? A change is logged and (when it goes off) warned about. */
    fun locationOn(): Boolean {
        val on = Permissions.isLocationEnabled(context)
        if (locationWasOn != on) {
            // Keep running either way; cells come back by themselves once location is on again.
            if (!on) warnings.locationOff() else warnings.cancel()
            rideLog.log(if (on) EventType.LOCATION_ON else EventType.LOCATION_OFF)
            locationWasOn = on
        }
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
    suspend fun record(snapshot: RadioSnapshot, reading: MotionReading, pressureHpa: Float?, estimate: Estimate, fix: GpsFix?): Boolean {
        val session = rideLog.sessionId ?: return false
        return runCatching { journal.record(session, snapshot, reading, pressureHpa, estimate, fix) }
            .onFailure { Log.e(TAG, "journal write failed", it) }
            .isSuccess
    }

    /** What keeps the app from seeing the network now, for the banner on the screen. */
    fun problem(locationOn: Boolean, snapshot: RadioSnapshot): TrackingProblem? = when {
        !Permissions.hasLocation(context) -> TrackingProblem.NO_LOCATION_PERMISSION
        !locationOn -> TrackingProblem.LOCATION_OFF
        snapshot.cells.isEmpty() -> TrackingProblem.NO_CELLS
        else -> null
    }

    private companion object {
        const val TAG = "ScanJournal"
    }
}
