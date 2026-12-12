package ir.metromax.engine

import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.distanceM

/** Tuning of [CallGpsFallback]. */
data class CallGpsConfig(
    /** A station ahead is taken when the fix is this close to it. */
    val reachM: Double = 400.0,
    /** A rougher fix than this cannot tell one station from the next (they are often 600 m to 1 km apart). */
    val maxAccuracyM: Float = 150f,
    /** An older fix says where the train was, not where it is. */
    val maxAgeMs: Long = 10_000L,
)

/**
 * While a phone call keeps the cells from being read ([CallDisruption.disrupted]), the GPS stands in for every station,
 * underground ones included (owner, Dec 2026): a station still ahead on the trip's plan within 400 m of a good fix is
 * where the train is, announced at once. Each station once per call; nothing behind the train, nothing off the plan,
 * no station the train only runs through. When the call ends the service stops asking and [reset] forgets it all, so
 * the cells (and, at ground-level stations, the usual GPS share) decide as before. Pure: no Android.
 */
class CallGpsFallback(
    private val network: MetroNetwork,
    private val config: CallGpsConfig = CallGpsConfig()
) {
    private val announced = HashSet<Int>()

    /**
     * The station to announce for [fix], or null. [trip]: where the trip stands (its plan starts at the current
     * station, or at the origin before the first one is known; that first station is never "ahead").
     */
    fun stationFor(trip: TripProgress?, fix: GpsFix?, now: Long): Int? {
        if (trip == null || fix == null) return null
        if (now - fix.timeMillis > config.maxAgeMs || fix.accuracyM > config.maxAccuracyM) return null
        val ahead = trip.plan.drop(1)
            .filter { network.isStop(it.lineId, it.stationId) && it.stationId !in announced }
        val nearest = ahead.mapNotNull { stop ->
            val station = network.stationById[stop.stationId] ?: return@mapNotNull null
            val lat = station.lat ?: return@mapNotNull null
            val lon = station.lon ?: return@mapNotNull null
            stop.stationId to distanceM(fix.lat, fix.lon, lat, lon)
        }.filter { it.second <= config.reachM }.minByOrNull { it.second } ?: return null
        announced += nearest.first
        return nearest.first
    }

    /** The call is over (or the trip changed): the next call starts afresh. */
    fun reset() = announced.clear()
}
