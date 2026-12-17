package ir.metromax.engine.detection

import ir.metromax.model.GpsFix

/** A precise point from before entering a tunnel is not a fresh observation. */
enum class GpsQuality {
    MISSING, REJECTED, STALE, POOR, WEAK, FAIR, GOOD, EXCELLENT;

    val arrival get() = this >= FAIR
    val approach get() = this >= WEAK
    val recovery get() = this >= GOOD
    val warning get() = !approach

    companion object {
        /** Validate before the jam filter so an impossible fix cannot poison its next comparison. */
        fun valid(fix: GpsFix): Boolean = fix.lat in -90.0..90.0 && fix.lon in -180.0..180.0 &&
            fix.accuracyM.isFinite() && fix.accuracyM > 0 &&
            (fix.speedMps == null || fix.speedMps.isFinite() && fix.speedMps >= 0)

        private const val BEST_M = 15f
        private const val GOOD_M = 30f
        private const val FAIR_M = 50f
        private const val WEAK_M = 100f
        private const val LIMIT_M = 200f

        /** The less reliable of age and accuracy determines the weight. */
        fun of(fix: GpsFix?, now: Long, rejected: Boolean = false): GpsQuality {
            fix ?: return MISSING
            val age = now - fix.timeMillis
            val radius = fix.accuracyM
            return when {
                age > DetectionConfig.EXPIRED_MS -> STALE
                rejected || !valid(fix) || age < 0 || radius > LIMIT_M ||
                    (fix.speedMps ?: 0f) > DetectionConfig.MAX_SPEED -> REJECTED
                age > DetectionConfig.AGING_MS || radius > WEAK_M -> POOR
                age > DetectionConfig.RECENT_MS -> POOR
                radius > FAIR_M -> WEAK
                radius > GOOD_M -> FAIR
                age > DetectionConfig.FRESH_MS || radius > BEST_M -> GOOD
                else -> EXCELLENT
            }
        }
    }
}
