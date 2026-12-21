package ir.metromax.notify

import ir.metromax.engine.EngineEvent

/** Keep important alerts independent of the routine station switch. */
object RideNotices {
    /** Full-screen alarms also require a notification. */
    fun showNear(important: Boolean, stations: Boolean, alarm: Boolean, fullScreen: Boolean) =
        if (important) alarm || fullScreen else stations

    /** Only an alarm for the same station in this scan can replace its arrival. */
    fun hasDestination(events: List<EngineEvent>, stationId: Int) =
        events.any { it is EngineEvent.DestinationReached && it.destinationId == stationId }
}
