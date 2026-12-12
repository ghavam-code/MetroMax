package ir.metromax.tracking

import ir.metromax.engine.GpsPositioning
import ir.metromax.model.GpsFix
import ir.metromax.model.TransitMode

/**
 * Metro or BRT, decided by itself: known metro cells mean the metro (underground there is no
 * sky); a precise GPS fix near a BRT station means the BRT. Either must hold for
 * [confirmScans] scans in a row to switch; in between (between two BRT stations, or GPS
 * lost in the street) the mode stays.
 */
class ModeArbiter(private val confirmScans: Int = 2) {
    var mode = TransitMode.METRO
        private set
    private var brtVotes = 0
    private var metroVotes = 0

    fun onScan(metroKnownCells: Int, nearBrt: Boolean): TransitMode {
        brtVotes = if (nearBrt) brtVotes + 1 else 0
        // A precise fix by a BRT station wins over a metro cell heard from the street.
        metroVotes = if (metroKnownCells > 0 && !nearBrt) metroVotes + 1 else 0
        if (mode != TransitMode.BRT && brtVotes >= confirmScans) mode = TransitMode.BRT
        if (mode != TransitMode.METRO && metroVotes >= confirmScans) mode = TransitMode.METRO
        return mode
    }

    fun reset() {
        mode = TransitMode.METRO; brtVotes = 0; metroVotes = 0
    }

    companion object {
        /** A fix this close to a BRT station (and this precise) counts as "on the BRT". */
        const val NEAR_BRT_M = 150.0
        const val PRECISE_M = 25f

        fun nearBrt(gps: GpsPositioning?, fix: GpsFix?, now: Long): Boolean {
            if (gps == null || fix == null || !gps.usable(
                    fix,
                    now
                ) || fix.accuracyM > PRECISE_M
            ) return false
            return (gps.nearest(fix)?.second ?: Double.MAX_VALUE) <= NEAR_BRT_M
        }
    }
}
