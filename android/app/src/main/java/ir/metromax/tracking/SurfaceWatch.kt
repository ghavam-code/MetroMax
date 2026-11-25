package ir.metromax.tracking

import ir.metromax.engine.Estimate
import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.distanceM

/**
 * Ground-level stations: the sky is open there, so the phone's GPS tells how near the next stop is.
 * The receiver is on only while the next station is such a station; it says "near" once, at
 * [NEAR_M] metres, and is re-armed when the person is [REARM_M] away again. The cells still
 * decide which station the person is at - the GPS only adds this early notice.
 */
class SurfaceWatch {
    private var announced: Int? = null

    /** The next station, when it is on the ground (the receiver is worth its battery). */
    fun target(network: MetroNetwork?, estimate: Estimate?): Int? {
        val next = estimate?.nextStationId ?: return null
        // The platform of the line the person rides: at Eram-e Sabz line 5 is on the ground, line 4 underground.
        return next.takeIf { network?.isSurface(it, estimate.lineId) == true }
    }

    /**
     * Should the receiver be on? Yes whenever a ground-level station is the next stop or the one the person is at:
     * there the GPS is always used (the owner's rule), whatever is saved elsewhere.
     */
    fun wanted(network: MetroNetwork?, estimate: Estimate?): Boolean =
        target(network, estimate) != null || estimate?.stationId?.let { network?.isSurface(it, estimate.lineId) } == true

    /** The station to announce now (within [NEAR_M] m, fix precise enough), or null. */
    fun check(network: MetroNetwork?, estimate: Estimate?, fix: GpsFix?, now: Long): Int? {
        val id = target(network, estimate)
        val station = id?.let { network?.stationById?.get(it) }
        val lat = station?.lat
        val lon = station?.lon
        if (id == null || lat == null || lon == null || fix == null) return null
        if (now - fix.timeMillis > MAX_AGE_MS || fix.accuracyM > MAX_ACCURACY_M) return null
        val d = distanceM(fix.lat, fix.lon, lat, lon)
        if (announced != id) {
            if (d <= NEAR_M) { announced = id; return id }
        } else if (d > REARM_M) announced = null
        return null
    }

    fun reset() { announced = null }

    companion object {
        const val NEAR_M = 500.0
        const val REARM_M = 800.0
        const val MAX_AGE_MS = 10_000L
        const val MAX_ACCURACY_M = 80f
    }
}
