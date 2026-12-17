package ir.metromax.tracking

import ir.metromax.engine.DEPARTURE_M
import ir.metromax.engine.onCourse
import ir.metromax.engine.EngineConfig
import ir.metromax.engine.Estimate
import ir.metromax.engine.SURFACE_APPROACH_ALERT_M
import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.distanceM

/** Keeps the receiver available and warns once per approach to the next ground-level station. */
class SurfaceWatch(private val config: EngineConfig = EngineConfig()) {
    private var announced: Int? = null

    /** The next station, when it is on the ground (the receiver is worth its battery). */
    /**
     * Whether the passenger gets off at [stationId] on this trip (its destination or a line change): only there does
     * the approach say "get ready to get off" with the alarm's sound; any other ground-level stop is announced like an
     * underground one (owner, Nov 2026).
     */
    companion object {
        private const val REARM_M = 800.0

        fun getsOffAt(estimate: Estimate?, stationId: Int): Boolean {
            val trip = estimate?.trip ?: return false
            return trip.trip.destinationId == stationId || trip.plan.any { it.stationId == stationId && it.isTransfer }
        }
    }

    fun target(network: MetroNetwork?, estimate: Estimate?): Int? {
        val next = estimate?.nextStationId ?: return null
        // The platform of the line the person rides: at Eram-e Sabz line 5 is on the ground, line 4 underground.
        return next.takeIf { network?.isSurface(it, estimate.lineId ?: estimate.trip?.plan?.getOrNull(1)?.lineId) == true }
    }

    /**
     * Should the receiver be on? Yes whenever a ground-level station is the next stop or the one the person is at:
     * there the GPS is always used (the owner's rule), whatever is saved elsewhere.
     */
    fun wanted(network: MetroNetwork?, estimate: Estimate?): Boolean =
        target(network, estimate) != null || estimate?.stationId?.let {
            network?.isSurface(
                it,
                estimate.lineId
            )
        } == true

    /** Reports the first valid fix within the warning radius, regardless of motion. */
    fun check(network: MetroNetwork?, estimate: Estimate?, fix: GpsFix?, now: Long): Int? {
        val id = target(network, estimate) ?: return null
        val station = network?.stationById?.get(id) ?: return null
        val lat = station.lat ?: return null
        val lon = station.lon ?: return null
        if (fix == null || now - fix.timeMillis !in 0..config.gpsMaxAgeMillis ||
            fix.accuracyM !in 0f..config.gpsMaxAccuracyM
        ) return null
        val distance = distanceM(fix.lat, fix.lon, lat, lon)
        if (announced == id) {
            if (estimate?.trip == null && distance > REARM_M) announced = null
            return null
        }
        if (distance > SURFACE_APPROACH_ALERT_M || !distance.isFinite()) return null
        val here = estimate?.stationId ?: estimate?.trip?.plan?.firstOrNull()?.stationId
        if (here != null && estimate != null) {
            val origin = network.stationById[here]
            if (origin?.lat != null && origin.lon != null &&
                distanceM(fix.lat, fix.lon, origin.lat, origin.lon) <= DEPARTURE_M + fix.accuracyM
            ) return null
            val line = estimate.lineId ?: estimate.trip?.plan?.getOrNull(1)?.lineId
            if (!network.onCourse(here, id, line, fix)) return null
        }
        announced = id
        return id
    }

    /** A new trip may approach the same station again. */
    fun reset() {
        announced = null
    }


}
