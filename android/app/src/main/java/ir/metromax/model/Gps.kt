package ir.metromax.model

import kotlin.math.cos
import kotlin.math.sqrt

/** One position fix from the phone's satellite receiver (GPS / GNSS). */
data class GpsFix(
    val timeMillis: Long,
    val lat: Double,
    val lon: Double,
    /** Radius of 68 % confidence, metres. */
    val accuracyM: Float,
    /** Ground speed in m/s, when the receiver reports one. */
    val speedMps: Float? = null,
    val bearing: Float? = null,
    val elapsedNanos: Long? = null,
)

/** Distance in metres; an equirectangular approximation, exact enough within a city. */
fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val kx = METERS_PER_DEGREE_LAT * cos(Math.toRadians((lat1 + lat2) / 2))
    val dx = (lon2 - lon1) * kx
    val dy = (lat2 - lat1) * METERS_PER_DEGREE_LAT
    return sqrt(dx * dx + dy * dy)
}

internal const val METERS_PER_DEGREE_LAT = 110_540.0
