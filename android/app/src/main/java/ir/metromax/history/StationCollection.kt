package ir.metromax.history

import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode

/** One line of the collection: its stations in running order and those already stamped. */
data class LineCollection(val line: Line, val stationIds: List<Int>, val stamped: Set<Int>) {
    val complete: Boolean get() = stationIds.isNotEmpty() && stamped.size == stationIds.size
    val percent: Int get() = if (stationIds.isEmpty()) 0 else stamped.size * 100 / stationIds.size
}

/** Which stations of each metro line have been ridden to. Stations no train stops at are not asked for. */
object StationCollection {
    fun of(network: MetroNetwork, visited: Set<Int>): List<LineCollection> =
        network.lines.filter { it.mode == TransitMode.METRO }.mapNotNull { line ->
            // The longest route first, so branches and short turns only add what it does not have.
            val stations = network.routesOfLine(line.id).sortedByDescending { it.stationIds.size }
                .flatMap { it.stopIds }.distinct()
            if (stations.isEmpty()) null
            else LineCollection(
                line,
                stations,
                stations.filterTo(LinkedHashSet()) { it in visited })
        }.sortedBy { it.line.ref }

    /** Stations of the whole network: (stamped, all). An interchange counts once. */
    fun total(lines: List<LineCollection>): Pair<Int, Int> =
        lines.flatMapTo(HashSet()) { it.stamped }.size to lines.flatMapTo(HashSet()) { it.stationIds }.size
}
