package ir.metromax.planner

/** The approach belongs only to the first ride of a geographic plan, never to a later transfer. */
internal fun GuidedWay.initialWalk(stop: Int?): Leg.Walk? {
    if (from.stationId != null || stop == null || boardingStop() != stop) return null
    return (way.legs.firstOrNull() as? Leg.Walk)?.takeIf { it.meters > 0 && it.seconds > 0 }
}

/** First ride's boarding stop. A coordinate origin has no station id; the plan still names where to board. */
internal fun GuidedWay.boardingStop(): Int? = way.rides.firstOrNull()?.stations?.firstOrNull()

/**
 * Stops of the opening ride sequence, so a BRT-only geographic trip can follow the planned line
 * without treating the boarding stop as already reached.
 */
internal fun GuidedWay.plannedRideStops(): List<Int> {
    val ids = mutableListOf<Int>()
    for (ride in way.rides) {
        if (ids.isEmpty()) ids.addAll(ride.stations)
        else if (ride.stations.firstOrNull() == ids.lastOrNull()) ids.addAll(ride.stations.drop(1))
        else break
    }
    return ids
}
