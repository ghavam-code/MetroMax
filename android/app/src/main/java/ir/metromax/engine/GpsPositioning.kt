package ir.metromax.engine

import ir.metromax.model.GpsFix
import ir.metromax.model.MotionState
import ir.metromax.model.distanceM
import kotlin.math.exp
import kotlin.math.max

/** Tuning of the GPS evidence (BRT: GPS first, cells as fallback). */
data class GpsConfig(
    /** A fix older than this is ignored (the receiver lost the sky). */
    val maxAgeMillis: Long = 10_000,
    /** A fix less precise than this is ignored: the cells decide instead. */
    val maxAccuracyM: Float = 35f,
    /** Half the length of a BRT platform: a bus at either end is still "at" the station. */
    val platformHalfM: Double = 25.0,
    /** Log-likelihood at the station itself (about two strong verified cells, see [EngineConfig.servingWeight]). */
    val weight: Double = 6.0,
    /** Below this speed the bus stands (m/s); above [movingMps] it drives. */
    val stillMps: Float = 1.0f,
    val movingMps: Float = 2.5f,
)

/**
 * Station evidence from a GPS fix: stations within reach get a boost that falls off with
 * the distance, scaled by the fix's own accuracy. Between stations nothing is near, so no
 * station is announced while the bus drives (the cells are not asked either: above ground
 * one cell covers several stations).
 */
class GpsPositioning(
    stations: Map<Int, Pair<Double, Double>>,
    private val config: GpsConfig = GpsConfig(),
) {
    @Volatile
    private var points: Map<Int, Pair<Double, Double>> = stations

    /** Stations with a known position (seed data plus positions learned on rides). */
    val located: Int get() = points.size

    fun positions(): Map<Int, Pair<Double, Double>> = points

    /** Replaces the station positions (learned positions arrive during a ride). */
    fun updateStations(stations: Map<Int, Pair<Double, Double>>) {
        points = stations
    }

    fun usable(fix: GpsFix?, now: Long): Boolean =
        fix != null && now - fix.timeMillis <= config.maxAgeMillis && fix.accuracyM <= config.maxAccuracyM

    /** The closest located station and its distance in metres. */
    fun nearest(fix: GpsFix): Pair<Int, Double>? =
        points.entries.minByOrNull { (_, p) -> distanceM(fix.lat, fix.lon, p.first, p.second) }
            ?.let { (id, p) -> id to distanceM(fix.lat, fix.lon, p.first, p.second) }

    fun evidence(fix: GpsFix): Evidence {
        // The fix's error plus the platform's own length; never narrower than a few metres.
        val sigma = max(fix.accuracyM.toDouble(), MIN_SIGMA_M) + config.platformHalfM
        val reach = sigma * REACH_SIGMAS
        val scores = HashMap<Int, Double>()
        for ((id, p) in points) {
            val d = distanceM(fix.lat, fix.lon, p.first, p.second)
            if (d > reach) continue
            val z = d / sigma
            scores[id] = config.weight * exp(-0.5 * z * z)
        }
        // A precise fix is a witness of its own (as good as two cells) for the station it is nearest to.
        val best = scores.maxByOrNull { it.value }?.key
        return Evidence(
            scores, knownServing = if (scores.isEmpty()) 0 else 1, unknownServing = 0,
            support = best?.let { mapOf(it to 2) }.orEmpty()
        )
    }

    /** Standing or driving, from the receiver's speed; null when it does not tell. */
    fun motion(fix: GpsFix): MotionState? {
        val v = fix.speedMps ?: return null
        return when {
            v <= config.stillMps -> MotionState.STILL
            v >= config.movingMps -> MotionState.MOVING
            else -> MotionState.UNKNOWN
        }
    }

    private companion object {
        const val MIN_SIGMA_M = 8.0
        const val REACH_SIGMAS = 3.0
    }
}
