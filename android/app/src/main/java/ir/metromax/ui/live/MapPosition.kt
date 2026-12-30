package ir.metromax.ui.live

import ir.metromax.model.GpsFix
import ir.metromax.model.RecentFix
import ir.metromax.model.distanceM
import kotlin.math.abs

/** Map-only estimate. A large disagreement is not proof that either provider is correct. */
internal data class MapPosition(val fix: GpsFix?, val approximate: Boolean, val conflict: Boolean) {
    companion object {
        const val GPS_MS = 15_000L
        private const val NETWORK_MS = 30_000L
        private const val MAX_TRANSIT_MPS = 50.0
        private const val ERROR_MARGIN = 3.0

        /** Allow movement between samples and several reported error radii before flagging a jump. */
        fun choose(gps: GpsFix?, network: GpsFix?, now: Long): MapPosition {
            val satellite = gps?.takeIf { it.valid(now, GPS_MS) }
            val cell = network?.takeIf { it.valid(now, NETWORK_MS) }
                ?: return MapPosition(satellite, false, false)
            if (satellite == null) return MapPosition(cell, true, false)
            val travel = abs(satellite.timeMillis - cell.timeMillis) / 1000.0 * MAX_TRANSIT_MPS
            val tolerance = travel + ERROR_MARGIN * (satellite.accuracyM + cell.accuracyM)
            return if (distanceM(satellite.lat, satellite.lon, cell.lat, cell.lon) > tolerance)
                MapPosition(cell, true, true) else MapPosition(satellite, false, false)
        }

        private fun GpsFix.valid(now: Long, limit: Long) =
            now - timeMillis in 0..limit && accuracyM > 0 && accuracyM <= RecentFix.MAX_ACCURACY_M &&
                lat in -90.0..90.0 && lon in -180.0..180.0 && (lat != 0.0 || lon != 0.0)
    }
}
