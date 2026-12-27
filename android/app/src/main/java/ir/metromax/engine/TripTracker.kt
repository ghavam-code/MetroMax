package ir.metromax.engine

import ir.metromax.model.BrtPlatforms
import ir.metromax.model.MetroNetwork
import ir.metromax.model.PlannedStop
import ir.metromax.model.TransitMode

/** What the user asked for: where to go and how early to be warned. */
data class Trip(
    val destinationId: Int,
    /** Warn this many stops before the destination (0 = only at the destination). */
    val alarmStopsBefore: Int = 1,
    /** Where the user says the trip starts; only steers the estimate, never recorded as data. */
    val originId: Int? = null,
    /**
     * A way of bus and metro (owner, Dec 2026): its stretches in order, each followed by its own tracker (the bus by
     * GPS alone, the metro by cells). Empty for a trip on one of them; the legs' own trips carry none ([WayLegs]).
     */
    val legs: List<TripLeg> = emptyList(),
    /** How the destination was chosen; missing old trips keep the previous id-based inference. */
    val destinationKind: ir.metromax.model.PlaceKind = BrtPlatforms.inferredKind(destinationId),
)

/** One stretch of a mixed way: one mode from a station to another, through [stationIds] (from first to last). */
data class TripLeg(val mode: TransitMode, val stationIds: List<Int>) {
    val fromId: Int get() = stationIds.first()
    val toId: Int get() = stationIds.last()
}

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

    /**
     * Arrived somewhere the plan did not expect. [wrongDirection] = the train is going the
     * opposite way (a neighbour of where we were that is not the planned next stop).
     */
    data class OffRoute(val stationId: Int, val expectedNextId: Int?, val wrongDirection: Boolean) :
        TripEvent
}

/** Follows the user along the planned journey; replans when they leave it. */
class TripTracker(private val network: MetroNetwork, private val selected: List<Int> = emptyList()) {
    var trip: Trip? = null
        private set
    private var plan: List<PlannedStop>? = null
    private var position: Int? = null
    private var preAlarmFired = false
    private var destinationFired = false

    fun start(trip: Trip, currentStationId: Int?) {
        precedingArrivalId = null
        lastArrivalId = null
        lastArrivalTime = null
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

    /** Predicts the off-route event before a suspect position can change the route. */
    fun unexpectedArrival(stationId: Int): Boolean {
        val currentPlan = plan ?: return false
        val pos = position ?: return false
        return currentPlan.indices.none { it >= pos && sameStop(currentPlan[it].stationId, stationId) }
    }

    private var lastArrivalId: Int? = null
    private var precedingArrivalId: Int? = null
    private var lastArrivalTime: Long? = null

    /** Accepts a rapid correction to the preceding station without treating it as boarding a wrong train. */
    fun onArrived(stationId: Int, timeMillis: Long? = null): List<TripEvent> {
        val trip = trip ?: return emptyList()
        val rapidCorrection = stationId == precedingArrivalId && timeMillis != null &&
                lastArrivalTime?.let { timeMillis - it in 0 until CORRECTION_WINDOW_MS } == true
        if (stationId != lastArrivalId) {
            precedingArrivalId = lastArrivalId
            lastArrivalId = stationId
            lastArrivalTime = timeMillis
        }
        val events = mutableListOf<TripEvent>()
        val oldPlan = plan
        val oldPos = position
        val idx = oldPlan?.let { stops ->
            stops.indices.firstOrNull { it >= (oldPos ?: 0) && sameStop(stops[it].stationId, stationId) }
                ?: stops.indexOfFirst { sameStop(it.stationId, stationId) }.takeIf { it >= 0 }
        }
        val goingBack = idx != null && oldPos != null && idx < oldPos
        // With an origin chosen the very first station is judged too (alarm-scenarios A2): a station one stop
        // short of the origin cannot be told from the wrong way out of it (A5) - the person answers "no" if meant.
        // Past the destination without hearing it (a phone call, a quick stop missed): the destination lies between the
        // last station and this one. That is the destination's alarm, not a wrong way (owner, Dec 2026).
        if (idx == null && oldPlan != null && oldPos != null && !destinationFired) {
            val via = network.plan(oldPlan[oldPos].stationId, stationId, destinationKind = trip.destinationKind)
            if (via != null && via.dropLast(1).any { sameStop(it.stationId, trip.destinationId) }) {
                position = oldPlan.lastIndex
                destinationFired = true
                return listOf(TripEvent.DestinationReached(trip.destinationId))
            }
        }
        if (idx == null || goingBack) {
            if (!rapidCorrection && oldPlan != null && oldPos != null && !sameStop(oldPlan[oldPos].stationId, stationId)) {
                val from = oldPlan[oldPos].stationId
                val wrongWay = goingBack || stationId in network.neighbors[from].orEmpty()
                events += TripEvent.OffRoute(stationId, nextStopAfter(oldPlan, oldPos), wrongWay)
            }
            replan(stationId)
        } else {
            position = idx
        }

        val left = stopsLeft() ?: return events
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
            stopsLeft = countStops(plan, pos + 1),
            totalStops = countStops(plan, 1),
            nextStationId = nextStopAfter(plan, pos),
            nextTransferStationId = rest.firstOrNull { it.isTransfer }?.stationId,
        )
    }

    /** Stops still ahead; stations the train passes without stopping do not count. */
    private fun stopsLeft(): Int? {
        val plan = plan ?: return null
        val pos = position ?: return null
        return countStops(plan, pos + 1)
    }

    private companion object {
        const val CORRECTION_WINDOW_MS = 240_000L
    }

    private fun isStop(stop: PlannedStop) = network.isStop(stop.lineId, stop.stationId)

    /** A logical BRT destination is reached at any of its platforms; an explicit platform stays exact. */
    private fun sameStop(planId: Int, arrived: Int): Boolean {
        if (planId == arrived) return true
        val dest = trip?.destinationId ?: return false
        val kind = trip?.destinationKind ?: BrtPlatforms.inferredKind(dest)
        return BrtPlatforms.matches(planId, dest, kind) && BrtPlatforms.matches(arrived, dest, kind)
    }

    private fun countStops(plan: List<PlannedStop>, from: Int) = plan.drop(from).count(::isStop)

    private fun nextStopAfter(plan: List<PlannedStop>, pos: Int): Int? =
        plan.drop(pos + 1).firstOrNull(::isStop)?.stationId

    private fun replan(fromStationId: Int?) {
        val trip = trip ?: return
        if (fromStationId == null) {
            plan = null
            position = null
            return
        }
        val index = selected.indexOf(fromStationId)
        val last = selected.lastOrNull()
        val route = if (index >= 0 && last != null && sameStop(last, trip.destinationId)) selected.drop(index) else emptyList()
        plan = if (route.size > 1 && route.all { it in network.stationById }) {
            route.mapIndexed { i, id ->
                val from = route.getOrNull(i - 1) ?: id
                val to = if (i == 0) route[1] else id
                val line = network.routes.firstOrNull { r ->
                    r.stopIds.indices.any { r.stopIds[it] == from && r.stopIds.getOrNull(it + 1) == to }
                }?.lineId
                PlannedStop(id, line, false)
            }
        } else network.plan(fromStationId, trip.destinationId, destinationKind = trip.destinationKind)
        position = if (plan != null) 0 else null
        // A new, longer route (wrong direction, missed transfer) deserves its own warning.
        plan?.let { if (countStops(it, 1) > trip.alarmStopsBefore) preAlarmFired = false }
    }
}
