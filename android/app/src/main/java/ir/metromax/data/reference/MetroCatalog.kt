package ir.metromax.data.reference

import ir.metromax.model.City
import ir.metromax.model.MetroNetwork

/**
 * The metro of every city at once: lines, stations and routes only. The sections that do not change with the city
 * chosen in Settings (profile, medals, points, my trips, games) read this; the others read the city's [ReferenceData].
 * Station and line ids are unique across the cities.
 */
class MetroCatalog(val network: MetroNetwork) {
    fun stationName(id: Int): String? = network.stationById[LegacyBrtIds.currentId(id)]?.nameFa

    /** The city a line belongs to. */
    fun cityOf(lineId: String): City {
        val net = network.lineById[lineId]?.network.orEmpty()
        return City.entries.firstOrNull { it.owns(net) } ?: City.Default
    }

    /** One city's metro, for what must stay the same whatever city is chosen. */
    fun cityNetwork(city: City): MetroNetwork {
        val lines = network.lines.filter { cityOf(it.id) == city }
        val ids = lines.mapTo(HashSet()) { it.id }
        val routes = network.routes.filter { it.lineId in ids }
        val stations = routes.flatMapTo(HashSet()) { it.stationIds }
        return MetroNetwork(
            lines, network.stations.filter { it.id in stations }, routes,
            searchAliases = network.searchAliases.filterKeys { it in stations },
        )
    }
}
