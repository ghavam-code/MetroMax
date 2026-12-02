package ir.metromax.planner

/**
 * The planned way of the ride being followed, when it has more than the metro in it (a walk, a bus): the live map
 * draws it. [id] tells one start from the next.
 */
data class GuidedWay(val id: Long, val from: Place, val to: Place, val way: PlannedWay)
