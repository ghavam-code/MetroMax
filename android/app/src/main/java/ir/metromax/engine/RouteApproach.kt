package ir.metromax.engine

import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TrackKey
import ir.metromax.model.distanceM

/** Remaining metres along a directed hop. Missing geometry uses a conservative endpoint check. */
internal fun MetroNetwork.remaining(
    from: Int, to: Int, line: String?, fix: GpsFix, direct: Double,
): Double {
    val a = stationById[from] ?: return direct
    val b = stationById[to] ?: return direct
    val startLat = a.lat ?: return direct
    val startLon = a.lon ?: return direct
    val endLat = b.lat ?: return direct
    val endLon = b.lon ?: return direct
    val key = TrackKey(line.orEmpty(), minOf(from, to), maxOf(from, to))
    val bends = geoBends[key].orEmpty()
    val tolerance = CORRIDOR_M + fix.accuracyM
    if (bends.isEmpty()) {
        val span = distanceM(startLat, startLon, endLat, endLon)
        return if (direct > span + tolerance) Double.POSITIVE_INFINITY else direct
    }
    // Walk backwards so each projection has an exact remaining polyline length.
    var lat = endLat
    var lon = endLon
    var total = 0.0
    var closest = Double.POSITIVE_INFINITY
    var remaining = Double.POSITIVE_INFINITY
    for (i in 0..bends.size) {
        val point = if (i == bends.size) null else bends[if (from < to) bends.lastIndex - i else i]
        val nextLat = point?.first ?: startLat
        val nextLon = point?.second ?: startLon
        val length = distanceM(lat, lon, nextLat, nextLon)
        if (length > 0) {
            val x = distanceM(lat, lon, fix.lat, fix.lon)
            val y = distanceM(nextLat, nextLon, fix.lat, fix.lon)
            val along = ((x*x + length*length - y*y) / (2*length)).coerceIn(0.0, length)
            val error = distanceM(fix.lat, fix.lon, lat + (nextLat-lat)*along/length, lon + (nextLon-lon)*along/length)
            if (error < closest) {
                closest = error
                remaining = total + along
            }
        }
        total += length
        lat = nextLat
        lon = nextLon
    }
    return if (closest <= tolerance) maxOf(remaining, direct) else Double.POSITIVE_INFINITY
}

internal fun MetroNetwork.onCourse(from: Int, to: Int, line: String?, fix: GpsFix): Boolean =
    remaining(from, to, line, fix, 0.0).isFinite()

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
