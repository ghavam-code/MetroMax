package ir.metromax.engine

import ir.metromax.engine.detection.GpsQuality
import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.distanceM

internal const val SURFACE_APPROACH_ALERT_M = 400.0

/**
 * The GPS's share in placing the user at a ground-level metro station (owner, Nov 2026). Above ground one cell covers
 * several stations and the phone often stays on the previous station's cell until the doors close, so a precise fix
 * has its own say there. Two opinions are mixed (a weighted average of probabilities):
 *
 *     P(station) = share × GPS(station) + (1 − share) × cells(station)
 *
 * - [share][GpsView.share] is the GPS's weight: [EngineConfig.gpsSharePlatform] (0.6) when the fix is at a platform
 *   ([EngineConfig.gpsPlatformM] plus the fix's error), down to [EngineConfig.gpsShareReach] (0.4) at
 *   [EngineConfig.gpsReachM] (500 m); beyond the reach the GPS has no say. The rest is the cells'.
 * - GPS(station) is how sure the fix is that the user is AT that platform: 1 at the platform, falling steeply with
 *   distance; what is left of the GPS's opinion is "between stations" (no station). A train held at a signal 300 m out
 *   is therefore not "there" yet, although the GPS's weight is about half.
 * - Only platforms on the ground ([MetroNetwork.isSurface] for the ridden line) take part; underground the GPS has no
 *   share (it would only be a stale fix from the street above).
 *
 * The fix never adds a witness ([Evidence.support]): a station only the GPS names is announced once the train stands.
 */
class SurfaceGps(private val network: MetroNetwork, private val config: EngineConfig) {

    /** The GPS's opinion on one scan: its [share] and, per ground-level station within reach, how sure it is the user is there. */
    class GpsView(
        val share: Double, val at: Map<Int, Double>, private val distances: Map<Int, Double>,
        private val platformRadius: Double
    ) {
        /** Whether the GPS places this station within the platform's arrival radius. */
        fun atPlatform(stationId: Int): Boolean =
            distances[stationId]?.let { it <= platformRadius } == true

        /** An approach hint for the expected stop, independent of the arrival thresholds. */
        fun approach(stationId: Int): Candidate? = distances[stationId]?.let { distance ->
            Candidate(
                stationId,
                if (distance <= SURFACE_APPROACH_ALERT_M) STRONG_APPROACH_SCORE else APPROACH_SCORE
            )
        }

        /** The mixed probability of [id], given the cells' belief [cells] in it. */
        fun mix(id: Int, cells: Double): Double = share * (at[id] ?: 0.0) + (1 - share) * cells
    }

    fun usable(fix: GpsFix?, now: Long): Boolean =
        fix != null && GpsQuality.of(fix, now).arrival && now - fix.timeMillis in 0..config.gpsMaxAgeMillis && fix.accuracyM <= config.gpsMaxAccuracyM

    /** The GPS's opinion, or null when the fix is unusable or no ground-level platform of [lineId] is within reach. */
    fun view(fix: GpsFix?, now: Long, lineId: String?): GpsView? {
        if (config.gpsSharePlatform <= 0.0 || !usable(fix, now)) return null
        fix!!
        val platform = config.gpsPlatformM + fix.accuracyM
        val reach = config.gpsReachM.coerceAtLeast(platform + 1.0)
        val at = HashMap<Int, Double>()
        val distances = HashMap<Int, Double>()
        var nearest = Double.MAX_VALUE
        for (s in network.stations) {
            val lat = s.lat ?: continue
            val lon = s.lon ?: continue
            if (!network.isSurface(s.id, lineId)) continue
            val d = distanceM(fix.lat, fix.lon, lat, lon)
            if (d > reach) continue
            distances[s.id] = d
            nearest = minOf(nearest, d)
            at[s.id] =
                if (d <= platform) 1.0 else ((reach - d) / (reach - platform)).let { it * it }
        }
        if (at.isEmpty()) return null
        // Two platforms both "at": the fix cannot tell them apart, its opinion is split.
        val sum = at.values.sum()
        if (sum > 1.0) at.replaceAll { _, v -> v / sum }
        val t = ((nearest - platform) / (reach - platform)).coerceIn(0.0, 1.0)
        val share = config.gpsSharePlatform + (config.gpsShareReach - config.gpsSharePlatform) * t
        return GpsView(share.coerceIn(0.0, 0.95), at, distances, platform)
    }

    private companion object {
        const val APPROACH_SCORE = 0.70
        const val STRONG_APPROACH_SCORE = 0.85
    }
}
