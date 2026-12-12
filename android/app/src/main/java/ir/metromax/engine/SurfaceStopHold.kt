package ir.metromax.engine

import ir.metromax.model.MotionState

/** Keeps a stationary position through a short GPS gap after a fresh fix placed it on the platform. */
internal class SurfaceStopHold {
    private var anchoredStation: Int? = null
    private var anchoredAt = 0L

    /** True only while still at the same station and the last platform fix is temporarily unavailable. */
    fun update(
        station: Int?,
        motion: MotionState,
        now: Long,
        usableFixAt: Long?,
        onPlatform: Boolean
    ): Boolean {
        if (station == null || motion != MotionState.STILL) {
            anchoredStation = null
            return false
        }
        if (usableFixAt != null) {
            anchoredStation = station.takeIf { onPlatform }
            anchoredAt = usableFixAt
            return false
        }
        if (anchoredStation != station || now - anchoredAt !in 0..HOLD_MS) anchoredStation = null
        return anchoredStation != null
    }

    private companion object {
        // The Golshahr recording lost valid fixes for about 74 seconds while still at the platform.
        const val HOLD_MS = 90_000L
    }
}
