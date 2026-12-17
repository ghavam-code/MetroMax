package ir.metromax.planner

/** Keep actual journey times visible. Preference is a bounded choice, never a fake ETA. */
object RoutePreference {
    const val WALK_LIMIT_M = 800
    private const val EXTRA_SECONDS = 15 * 60

    /** Keep an explicit bus start, or a substantially quicker route, ahead of the metro. */
    fun choose(fast: PlannedWay?, metro: PlannedWay?, explicitBus: Boolean): PlannedWay? {
        if (fast == null) return metro
        if (explicitBus || metro == null || fast.rides.isEmpty()) return fast
        val walks = metro.legs.filterIsInstance<Leg.Walk>().sumOf { it.meters }
        return if (walks <= WALK_LIMIT_M && metro.seconds <= fast.seconds + EXTRA_SECONDS) metro else fast
    }
}
