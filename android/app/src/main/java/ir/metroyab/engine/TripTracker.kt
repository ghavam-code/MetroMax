package ir.metroyab.engine

import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.PlannedStop

/** What the user asked for: where to go and how early to be warned. */
data class Trip(
    val destinationId: Int,
    /** Warn this many stops before the destination (0 = only at the destination). */
    val alarmStopsBefore: Int = 1,
    /** Where the user says the trip starts; only steers the estimate, never recorded as data. */
    val originId: Int? = null,
)

data class TripProgress(
    val trip: Trip,
    /** Remaining plan, starting at the current station (or origin if not started). */
    val plan: List<PlannedStop>,
    /** Stops left until the destination (0 = arrived). Null until we know where we are. */
    val stopsLeft: Int?,
    /** Stops of the whole plan, from where it was (re)planned. */
    val totalStops: Int?,
    val nextStationId: Int?,
    /** Next line change on the way, if any. */
    val nextTransferStationId: Int?,
)

sealed interface TripEvent {
    data class PreAlarm(val destinationId: Int, val stopsLeft: Int) : TripEvent
    data class DestinationReached(val destinationId: Int) : TripEvent
}

/** Follows the user along the planned journey; replans when they leave it. */
class TripTracker(private val network: MetroNetwork) {
    var trip: Trip? = null
        private set
    private var plan: List<PlannedStop>? = null
    private var position: Int? = null
    private var preAlarmFired = false
    private var destinationFired = false

    fun start(trip: Trip, currentStationId: Int?) {
        this.trip = trip
        preAlarmFired = false
        destinationFired = false
        replan(currentStationId)
    }

    fun clear() {
        trip = null
        plan = null
        position = null
    }

    /** Stations on the planned path (used to bias the belief). */
    fun pathStations(): Set<Int> = plan?.mapTo(HashSet()) { it.stationId }.orEmpty()

    fun onArrived(stationId: Int): List<TripEvent> {
        val trip = trip ?: return emptyList()
        val idx = plan?.indexOfFirst { it.stationId == stationId }?.takeIf { it >= 0 }
        if (idx == null) replan(stationId) else position = idx

        val left = stopsLeft() ?: return emptyList()
        val events = mutableListOf<TripEvent>()
        if (left == 0 && !destinationFired) {
            destinationFired = true
            events += TripEvent.DestinationReached(trip.destinationId)
        } else if (left in 1..trip.alarmStopsBefore && !preAlarmFired) {
            preAlarmFired = true
            events += TripEvent.PreAlarm(trip.destinationId, left)
        }
        return events
    }

    fun progress(): TripProgress? {
        val trip = trip ?: return null
        val plan = plan
        val pos = position
        if (plan == null || pos == null) {
            return TripProgress(trip, emptyList(), null, null, null, null)
        }
        val rest = plan.drop(pos)
        return TripProgress(
            trip = trip,
            plan = rest,
            stopsLeft = rest.size - 1,
            totalStops = plan.size - 1,
            nextStationId = rest.getOrNull(1)?.stationId,
            nextTransferStationId = rest.firstOrNull { it.isTransfer }?.stationId,
        )
    }

    private fun stopsLeft(): Int? {
        val plan = plan ?: return null
        val pos = position ?: return null
        return plan.size - 1 - pos
    }

    private fun replan(fromStationId: Int?) {
        val trip = trip ?: return
        if (fromStationId == null) {
            plan = null
            position = null
            return
        }
        plan = network.plan(fromStationId, trip.destinationId)
        position = if (plan != null) 0 else null
        // A new, longer route (wrong direction, missed transfer) deserves its own warning.
        plan?.let { if (it.size - 1 > trip.alarmStopsBefore) preAlarmFired = false }
    }
}
