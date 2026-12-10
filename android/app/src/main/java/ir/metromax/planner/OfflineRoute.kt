package ir.metromax.planner

/** A completed planning attempt tied to its endpoints, so either tab can reject a stale result. */
internal data class OfflineRoute(val from: Place, val to: Place, val way: GuidedWay?) {
    /** A route may be displayed only until either endpoint changes. */
    fun matches(origin: Place?, destination: Place?) = from == origin && to == destination
}
