package ir.metroyab.tracking

import ir.metroyab.engine.GpsPositioning
import ir.metroyab.model.GpsFix
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.ServingKey
import ir.metroyab.model.TransitMode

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

    fun reset() { mode = TransitMode.METRO; brtVotes = 0; metroVotes = 0 }

    companion object {
        /** A fix this close to a BRT station (and this precise) counts as "on the BRT". */
        const val NEAR_BRT_M = 150.0
        const val PRECISE_M = 25f

        fun nearBrt(gps: GpsPositioning?, fix: GpsFix?, now: Long): Boolean {
            if (gps == null || fix == null || !gps.usable(fix, now) || fix.accuracyM > PRECISE_M) return false
            return (gps.nearest(fix)?.second ?: Double.MAX_VALUE) <= NEAR_BRT_M
        }
    }
}

/**
 * Learns which cells cover which BRT station while the GPS is sure where the bus is, so the
 * cells can stand in when the sky is lost (tall buildings, tunnels, a receiver that fails).
 * Only standing at a station with a precise fix teaches: a driving bus is between stations.
 */
class StationLearner(
    private val maxDistanceM: Double = 30.0,
    private val maxAccuracyM: Float = 20f,
    private val maxSpeedMps: Float = 1.5f,
) {
    /** The station the fix places us at and the serving cells heard there; null when unsure. */
    fun observe(gps: GpsPositioning, fix: GpsFix?, snapshot: RadioSnapshot, now: Long): Pair<Int, List<ServingKey>>? {
        if (fix == null || !gps.usable(fix, now) || fix.accuracyM > maxAccuracyM) return null
        if ((fix.speedMps ?: 0f) > maxSpeedMps) return null
        val (station, d) = gps.nearest(fix) ?: return null
        if (d > maxDistanceM) return null
        val cells = snapshot.cells.filter { it.registered }.mapNotNull { it.servingKey }.distinct()
        return if (cells.isEmpty()) null else station to cells
    }

    companion object {
        /** A learned cell counts once it was heard at its station this often. */
        const val MIN_SAMPLES = 3
    }
}
