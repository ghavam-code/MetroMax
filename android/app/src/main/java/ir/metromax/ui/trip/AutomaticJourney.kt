package ir.metromax.ui.trip

import ir.metromax.engine.TripLeg
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode
import ir.metromax.planner.PlannedWay
import ir.metromax.planner.tripLegs

/** Determines the stations the tracker can follow, including a walk after the last bus stop. */
internal data class AutomaticJourney(
    val destination: Int,
    val origin: Int?,
    val legs: List<TripLeg>
) {
    companion object {
        fun from(
            way: PlannedWay,
            network: MetroNetwork,
            detectedStation: Int?,
            destination: ir.metromax.planner.Place? = null,
        ): AutomaticJourney? {
            val mixed = way.tripLegs { network.lineById[it]?.mode }
            if (mixed.isNotEmpty()) return AutomaticJourney(
                destination?.trackedDestination(mixed.last().toId)?.first ?: mixed.last().toId,
                detectedStation?.takeIf { it in mixed.first().stationIds }, mixed
            )
            val ride = way.rides.firstOrNull() ?: return null
            val mode = network.lineById[ride.lineId]?.mode ?: return null
            if (mode == TransitMode.BRT) return AutomaticJourney(
                destination?.trackedDestination(way.rides.last().stations.last())?.first
                    ?: way.rides.last().stations.last(),
                detectedStation?.takeIf { it in ride.stations }, emptyList()
            )
            val metro =
                way.metroPart { network.lineById[it]?.mode == TransitMode.METRO } ?: return null
            return AutomaticJourney(metro.to, metro.from, emptyList())
        }
    }
}
