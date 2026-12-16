package ir.metromax.engine

import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route

/** Match the whole first leg to avoid directing riders onto a short service before a branch. */
internal fun TripProgress.boardingRoute(network: MetroNetwork): Route? {
    val origin = plan.firstOrNull()?.stationId ?: return null
    if (origin != trip.originId && (stopsLeft == null || stopsLeft != totalStops)) return null
    val line = plan.getOrNull(1)?.lineId ?: return null
    val stops = plan.drop(1).takeWhile { it.lineId == line }
        .map { it.stationId }.filter { network.isStop(line, it) }
    if (stops.isEmpty()) return null
    return network.routes.firstOrNull { route ->
        if (route.lineId != line) return@firstOrNull false
        val served = route.stopIds
        val start = served.indexOf(origin)
        start >= 0 && served.drop(start + 1).take(stops.size) == stops
    }
}
