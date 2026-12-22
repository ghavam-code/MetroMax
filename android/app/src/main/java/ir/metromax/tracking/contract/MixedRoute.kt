package ir.metromax.tracking.contract

import ir.metromax.engine.TripLeg

/** The full itinerary and a snapshot of the tracker cursor, including during a handover without a fix. */
data class MixedRoute(val legs: List<TripLeg>, val active: Int) {
    /** The platform just left remains detectable while walking to the next boarding point. */
    fun atTransfer(station: Int): Boolean = legs.getOrNull(active - 1)?.toId == station

    val destination get() = legs.last().toId

    /** Only an observed station on this leg can move its marker. A planned origin is not a fix. */
    fun position(leg: Int, stationId: Int?): Int = when {
        leg == active - 1 && legs[leg].toId == stationId -> legs[leg].stationIds.lastIndex
        leg < active -> legs[leg].stationIds.size
        leg > active || stationId == null -> -1
        else -> legs[leg].stationIds.indexOf(stationId)
    }
}
