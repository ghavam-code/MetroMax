package ir.metromax.engine

import ir.metromax.engine.detection.GpsQuality
import ir.metromax.model.GpsFix
import ir.metromax.model.distanceM

/**
 * Drops the positions of a jammed receiver (owner, Dec 2026: parts of the city have GPS jammers). A jammed receiver
 * jumps: a fix that would need more than [maxSpeedMps] (200 km/h) to reach from the last good one, or reports such a
 * speed itself, is refused, and so is everything after it until [recoverAfter] plausible fixes in a row. The two
 * fixes' own error radii are taken off the distance first, so a rough fix is not mistaken for a jump.
 * Fed once per scan with the receiver's newest fix.
 */
class GpsJamFilter(private val maxSpeedMps: Double = 200 / 3.6, private val recoverAfter: Int = 3) {
    private var accepted: GpsFix? = null
    private var newest: GpsFix? = null
    private var good = 0

    var jammed = false
        private set

    /** [fix] when it is believable, else null. The same fix asked again gets the same answer. */
    fun accept(fix: GpsFix?): GpsFix? {
        if (fix == null || !GpsQuality.valid(fix) || fix.timeMillis < (newest?.timeMillis ?: Long.MIN_VALUE)) return null
        if (newest?.timeMillis == fix.timeMillis) return if (jammed) null else accepted
        // While jammed the fixes are compared with each other: a receiver that settles again is believed again.
        val from = if (jammed) newest else accepted
        newest = fix
        val jump = jumps(from, fix)
        if (jammed) {
            good = if (jump) 0 else good + 1
            if (good < recoverAfter) return null
            jammed = false
        } else if (jump) {
            jammed = true
            good = 0
            return null
        }
        accepted = fix
        return fix
    }

    fun reset() {
        accepted = null
        newest = null
        good = 0
        jammed = false
    }

    private fun jumps(from: GpsFix?, to: GpsFix): Boolean {
        if ((to.speedMps ?: 0f) > maxSpeedMps) return true
        if (from == null || to.timeMillis <= from.timeMillis) return false
        val moved = distanceM(from.lat, from.lon, to.lat, to.lon) - from.accuracyM - to.accuracyM
        return moved / ((to.timeMillis - from.timeMillis) / 1000.0) > maxSpeedMps
    }
}
