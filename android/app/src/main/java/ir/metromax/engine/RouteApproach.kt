package ir.metromax.engine

import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TrackKey
import ir.metromax.model.distanceM

/** Project onto the real hop when available. A straight chord is unreliable on curved routes. */
internal fun MetroNetwork.onCourse(from: Int, to: Int, line: String?, fix: GpsFix): Boolean {
    val key = TrackKey(line ?: return true, minOf(from, to), maxOf(from, to))
    val bends = geoBends[key]?.takeIf { it.isNotEmpty() } ?: return true
    val a = stationById[key.stationA] ?: return true
    val b = stationById[key.stationB] ?: return true
    var lat = a.lat ?: return true
    var lon = a.lon ?: return true
    val endLat = b.lat ?: return true
    val endLon = b.lon ?: return true
    val tolerance = CORRIDOR_M + fix.accuracyM
    for (i in 0..bends.size) {
        val nextLat = bends.getOrNull(i)?.first ?: endLat
        val nextLon = bends.getOrNull(i)?.second ?: endLon
        val length = distanceM(lat, lon, nextLat, nextLon)
        val start = distanceM(lat, lon, fix.lat, fix.lon)
        val end = distanceM(nextLat, nextLon, fix.lat, fix.lon)
        if (minOf(start, end) <= tolerance) return true
        if (length > 0) {
            val along = (start * start + length * length - end * end) / (2 * length)
            if (along in 0.0..length && start * start - along * along <= tolerance * tolerance) return true
        }
        lat = nextLat
        lon = nextLon
    }
    return false
}

private const val CORRIDOR_M = 45.0
internal const val DEPARTURE_M = 60.0

/** Only distinct fixes advancing toward the planned platform can bridge a brief loss of GPS. */
internal class PlatformApproach(private val requireBraking: Boolean = false) {
    private var target: Int? = null
    private var lastTime = Long.MIN_VALUE
    private var previousDistance = 0.0
    private var approachStart = 0.0
    private var brakingAt: Long? = null
    private var previousSpeed: Float? = null
    private var closeAt: Long? = null

    /** Discard evidence when a trip or the expected stop changes. */
    fun reset() {
        target = null
        lastTime = Long.MIN_VALUE
        closeAt = null
        previousSpeed = null
        brakingAt = null
    }

    /** A slow approach or a second nearby fix after a gap supports a stop without radio motion. */
    fun reached(id: Int, distance: Double, fix: GpsFix): Boolean {
        if (target != id) {
            reset()
            target = id
        }
        if (fix.timeMillis <= lastTime || fix.accuracyM !in 0f..MAX_ERROR_M || !distance.isFinite()) return false
        if (lastTime != Long.MIN_VALUE && fix.timeMillis - lastTime > GAP_MS) reset()
        target = id
        if (lastTime == Long.MIN_VALUE || distance > previousDistance + ADVANCE_M) {
            approachStart = distance
            brakingAt = null
        }
        val nearer = lastTime != Long.MIN_VALUE && previousDistance - distance >= ADVANCE_M
        val slowing = (previousSpeed ?: 0f) > SLOW_MPS && fix.speedMps?.let { it in 0f..SLOW_MPS } == true
        // Several small advances can add up to a stop before the platform roof blocks GPS.
        val speed = fix.speedMps
        if (distance > PLATFORM_M || speed == null || speed !in 0f..BRAKING_MPS) {
            brakingAt = null
        } else if ((previousSpeed ?: 0f) >= RUNNING_MPS) {
            brakingAt = fix.timeMillis
        }
        val braking = brakingAt?.let { fix.timeMillis - it in BRAKING_MS..DWELL_MS } == true &&
            distance < previousDistance && approachStart - distance >= ADVANCE_M
        lastTime = fix.timeMillis
        previousDistance = distance
        previousSpeed = fix.speedMps
        val since = closeAt
        if (distance > PLATFORM_M || (since != null && fix.timeMillis - since > GAP_MS)) closeAt = null
        if (distance > PLATFORM_M) return false
        if (requireBraking) return braking
        if (braking) return true
        if (closeAt == null && nearer) closeAt = fix.timeMillis
        val elapsed = closeAt?.let { fix.timeMillis - it } ?: return false
        val resumed = elapsed >= MIN_GAP_MS
        val slow = (fix.speedMps ?: 0f) <= SLOW_MPS
        return nearer && slowing || elapsed in DWELL_MS..GAP_MS && (slow || resumed)
    }

    private companion object {
        const val BRAKING_MS = 5_000L
        const val RUNNING_MPS = 4f
        const val BRAKING_MPS = 2f
        const val MAX_ERROR_M = 40f
        const val ADVANCE_M = 12.0
        const val SLOW_MPS = 1.5f
        const val PLATFORM_M = 85.0
        const val MIN_GAP_MS = 30_000L
        const val DWELL_MS = 12_000L
        const val GAP_MS = 90_000L
    }
}
