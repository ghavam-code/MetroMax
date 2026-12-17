package ir.metromax.engine.detection

/** Independent time and distance gates for observations, not the route planner's walking limits. */
internal object DetectionConfig {
    const val FRESH_MS = 5_000L
    const val RECENT_MS = 10_000L
    const val AGING_MS = 20_000L
    const val EXPIRED_MS = 30_000L
    const val VERY_STRONG_MS = 6_000L
    const val STRONG_MS = 9_000L
    const val NORMAL_MS = 15_000L
    const val COOLDOWN_MS = 30_000L
    const val PLATFORM_M = 85.0
    const val MIN_BUS_TRAVEL_M = 130.0
    const val MAX_HOP_MS = 240_000L
    const val FULL = 100
    const val STRONG = 80
    const val MEDIUM = 60
    const val TENTATIVE = 30
    const val MAX_SPEED = 55f
}
