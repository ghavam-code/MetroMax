package ir.metromax.tracking

import ir.metromax.engine.detection.GpsQuality
import ir.metromax.tracking.contract.TrackingProblem

/** Keep radio gaps silent in tunnels. A bad bus fix must persist before showing a silent banner. */
internal class PositionWarning {
    private var badSince: Long? = null
    private var restoredAt: Long? = null
    private var visible = false

    fun reset() {
        badSince = null
        restoredAt = null
        visible = false
    }

    fun resolve(base: TrackingProblem?, bus: Boolean, quality: GpsQuality, now: Long): TrackingProblem? {
        if (!bus || base != null && base != TrackingProblem.NO_CELLS) {
            reset()
            return base
        }
        if (quality.warning) {
            restoredAt = null
            val start = badSince ?: now.also { badSince = it }
            if (now - start >= STARTUP_MS) visible = true
        } else {
            badSince = null
            val start = restoredAt ?: now.also { restoredAt = it }
            if (now - start >= RESTORE_MS) visible = false
        }
        return TrackingProblem.GPS_POOR.takeIf { visible }
    }

    private companion object {
        const val STARTUP_MS = 12_000L
        const val RESTORE_MS = 3_000L
    }
}
