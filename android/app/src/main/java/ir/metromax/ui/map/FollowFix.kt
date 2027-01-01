package ir.metromax.ui.map

import ir.metromax.model.GpsFix

/** Camera freshness uses the receiver's boot clock independently of the tracking filters. */
internal object FollowFix {
    private const val LIMIT = 100f
    private const val MAX_NS = 15_000_000_000L
    private const val NS_PER_MS = 1_000_000L

    /** Zero means fall back now. At the inclusive boundary schedule one final check. */
    fun remaining(fix: GpsFix?, now: Long): Long {
        val stamp = fix?.elapsedNanos ?: return 0
        if (stamp <= 0L || stamp > now || !fix.lat.isFinite() || !fix.lon.isFinite() ||
            fix.lat !in -90.0..90.0 || fix.lon !in -180.0..180.0 ||
            (fix.lat == 0.0 && fix.lon == 0.0) ||
            !(fix.accuracyM.isFinite() && fix.accuracyM > 0f && fix.accuracyM < LIMIT)
        ) return 0
        val age = now - stamp
        return if (age > MAX_NS) 0 else (MAX_NS - age) / NS_PER_MS + 1
    }

    /** Compare source timestamps, never the animation frame. A tie keeps the precise GPS fix. */
    fun camera(orange: Boolean, yellow: Boolean, orangeFresh: Boolean, orangeAt: Long = 0, yellowAt: Long = 0): Target = when {
        orange && orangeFresh && (!yellow || orangeAt >= yellowAt) -> Target.ORANGE
        yellow -> Target.YELLOW
        else -> Target.HOLD
    }

    enum class Target { ORANGE, YELLOW, HOLD }
}
