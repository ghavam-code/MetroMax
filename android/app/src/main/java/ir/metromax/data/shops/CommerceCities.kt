package ir.metromax.data.shops

import ir.metromax.data.reference.MetroCatalog
import ir.metromax.model.City
import ir.metromax.model.MetroNetwork

/** Resolves older listings from their existing stops and lines without defaulting an unknown seller to a city. */
internal object CommerceCities {
    /** A recorded city is authoritative. Legacy evidence must point to exactly one known city. */
    fun resolve(
        cityId: String,
        catalog: MetroCatalog?,
        stations: List<Int>,
        lines: List<String> = emptyList(),
    ): City? {
        if (cityId.isNotBlank()) return City.entries.firstOrNull { it.id == cityId }
        val known = catalog ?: return null
        val stationLines = stations.map { known.network.linesOf(it).map { line -> line.id } }
        if (stationLines.any { it.isEmpty() } || lines.any { it !in known.network.lineById }) return null
        return (lines + stationLines.flatten()).map(known::cityOf).distinct().singleOrNull()
    }

    /** A city cannot be saved with a stop or line from another city's network. */
    fun accepts(
        network: MetroNetwork,
        stations: List<Int>,
        lines: List<String> = emptyList()
    ): Boolean =
        stations.all { it in network.stationById } && lines.all { it in network.lineById }
}
