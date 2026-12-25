package ir.metromax.engine

import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route

/** Match the whole first leg to avoid directing riders onto a short service before a branch. */
internal fun TripProgress.boardingRoute(network: MetroNetwork): Route? {
    val origin = plan.firstOrNull()?.stationId ?: return null
    // A coordinate start leaves originId empty; the seeded first stop still names the boarding platform.
    if (trip.originId != null && origin != trip.originId &&
        (stopsLeft == null || stopsLeft != totalStops)
    ) return null
    if (trip.originId == null && stopsLeft != null && stopsLeft != totalStops) return null
    val line = plan.getOrNull(1)?.lineId ?: return null
    return network.serviceFor(origin, line, plan.drop(1))
}

/** A shared prefix is insufficient when services diverge. Never guess which terminal is signed. */
internal fun MetroNetwork.serviceFor(origin: Int, line: String, remaining: List<ir.metromax.model.PlannedStop>): Route? {
    val network = this
    val stops = remaining.takeWhile { it.lineId == line }
        .map { it.stationId }.filter { network.isStop(line, it) }
    if (stops.isEmpty()) return null
    val matches = network.routes.filter { route ->
        if (route.lineId != line) return@filter false
        val served = route.stopIds
        val start = served.indexOf(origin)
        start >= 0 && served.drop(start + 1).take(stops.size) == stops
    }
    return matches.distinctBy { it.stopIds.lastOrNull() }.singleOrNull()
}
