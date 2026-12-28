package ir.metromax.planner

import ir.metromax.model.AppLanguage
import ir.metromax.model.BrtPlatforms
import ir.metromax.model.PlaceKind
import ir.metromax.model.distanceM
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode
import ir.metromax.schedule.LineTiming

/** Search the same graph with different boarding rules so alternatives retain real walks. */
class RouteAlternatives(
    private val network: MetroNetwork,
    times: Map<String, LineTiming>,
    language: AppLanguage = AppLanguage.Default,
    unknownStation: String = "",
) {
    private val planner = TripPlanner(network, times, language = language, unknownStation = unknownStation)

    /** For a station on the other network, include the walk from its actual location. */
    private fun endpoint(place: Place, mode: TransitMode): Place {
        val id = place.stationId ?: return place
        if (network.isBrtStation(id) == (mode == TransitMode.BRT)) return place
        val station = network.stationById[id] ?: return place
        return Place(place.name, station.lat ?: return place, station.lon ?: return place)
    }

    /** No walking-only result may be labelled as a ride. */
    fun only(from: Place, to: Place, nowS: Int, mode: TransitMode): PlannedWay? =
        planner.plan(endpoint(from, mode), endpoint(to, mode), nowS, mode)
            ?.takeIf { it.rides.isNotEmpty() }

    /** Offer a different alighting point only by consent. The gap is not a walkable graph edge. */
    fun otherPlatform(from: Place, to: Place, nowS: Int, exact: PlannedWay?): PlatformOption? {
        val id = to.stationId ?: return null
        if (to.kind != PlaceKind.PLATFORM || BrtPlatforms.platforms(id).size < 2) return null
        val chosen = network.stationById[id] ?: return null
        val way = planner.plan(from, to.copy(kind = PlaceKind.LOGICAL), nowS) ?: return null
        val last = way.rides.lastOrNull()?.stations?.lastOrNull() ?: return null
        if (last == id || last !in BrtPlatforms.platforms(id)) return null
        val stop = network.stationById[last] ?: return null
        val lat = stop.lat ?: return null
        val lon = stop.lon ?: return null
        val metres = distanceM(lat, lon, chosen.lat ?: return null, chosen.lon ?: return null)
        val seconds = (metres / PlannerConfig().walkMps).toInt()
        if (exact != null && way.seconds + seconds >= exact.seconds) return null
        return PlatformOption(to.copy(stationId = last, lat = lat, lon = lon), way, metres.toInt(), seconds)
    }

    /** Automatic GPS origins are free points. A manually selected bus stop remains a valid choice. */
    fun preferred(
        from: Place, to: Place, nowS: Int,
        metro: PlannedWay? = only(from, to, nowS, TransitMode.METRO),
    ): PlannedWay? {
        val fast = planner.plan(from, to, nowS)
        val bus = from.stationId?.let(network::isBrtStation) == true
        return RoutePreference.choose(fast, metro, bus)
    }
}

/** A separate preview, never a confirmation of arrival on the requested side. */
data class PlatformOption(val stop: Place, val way: PlannedWay, val metres: Int, val seconds: Int)
