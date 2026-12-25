package ir.metromax.planner

/** The approach belongs only to the first ride of a geographic plan, never to a later transfer. */
internal fun GuidedWay.initialWalk(stop: Int?): Leg.Walk? {
    if (from.stationId != null || stop == null || way.rides.firstOrNull()?.stations?.firstOrNull() != stop) return null
    return (way.legs.firstOrNull() as? Leg.Walk)?.takeIf { it.meters > 0 && it.seconds > 0 }
}
