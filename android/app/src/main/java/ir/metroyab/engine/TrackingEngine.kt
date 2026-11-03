package ir.metroyab.engine

import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.MotionReading
import ir.metroyab.model.MotionState
import ir.metroyab.model.RadioSnapshot

data class Candidate(val stationId: Int, val probability: Double)

/** Everything the UI and notifications need after one scan. */
data class Estimate(
    val timeMillis: Long,
    /** Last station we are confident the user reached (stable; null = unknown). */
    val stationId: Int?,
    val probability: Double,
    val previousStationId: Int?,
    /** Next station: from the trip plan, else from the direction of travel. */
    val nextStationId: Int?,
    val candidates: List<Candidate>,
    val motion: MotionState,
    val knownServing: Int,
    val unknownServing: Int,
    val trip: TripProgress?,
    /** Ask the user "are you at X?" (null = don't ask). */
    val confirmStationId: Int?,
    /** Line of the platform we are on, when the cells tell (interchanges have one per line). */
    val lineId: String? = null,
    /** Direction of the platform we are on, when the cells tell (side platforms). */
    val routeId: String? = null,
    /** Direction of travel: the platform's, else the route from the previous to this station. */
    val travelRouteId: String? = null,
    /** False while passing a station where trains do not stop. */
    val stationStops: Boolean = true,
) {
    companion object {
        val Empty = Estimate(0, null, 0.0, null, null, emptyList(), MotionState.UNKNOWN, 0, 0, null, null)
    }
}

sealed interface EngineEvent {
    /** [stops] = false: passing a station under construction (no pop-up for it). */
    data class Arrived(val stationId: Int, val nextStationId: Int?, val trip: TripProgress?, val stops: Boolean = true) : EngineEvent
    data class OffRoute(val stationId: Int, val expectedNextId: Int?, val wrongDirection: Boolean) : EngineEvent
    data class PreAlarm(val destinationId: Int, val stopsLeft: Int) : EngineEvent
    data class DestinationReached(val destinationId: Int) : EngineEvent
}

data class EngineUpdate(val estimate: Estimate, val events: List<EngineEvent>)

/**
 * Pure Kotlin, no Android types: radio snapshot + motion in, station estimate + events out.
 * Not thread-safe; the tracking service calls it from one coroutine.
 */
class TrackingEngine(
    private val network: MetroNetwork,
    private val knowledge: CellKnowledge,
    private val config: EngineConfig = EngineConfig(),
) {
    private val belief = BeliefTracker(network, config)
    private val trips = TripTracker(network)

    private var current: Int? = null
    private var previous: Int? = null
    private var currentLine: String? = null
    /** Direction of the platform we are on, when its cell tells (side platforms). */
    private var currentRoute: String? = null
    /** (station, route) already warned about, so the wrong-platform warning fires once. */
    private var warnedPlatform: Pair<Int, String>? = null
    private var candidate: Int? = null
    private var candidateScore = 0
    /** Station the user just answered "no" to; not asked again until the train moves. */
    private var rejectedConfirm: Int? = null
    private var last: Estimate = Estimate.Empty

    val hasCellData: Boolean get() = !knowledge.isEmpty

    fun onScan(snapshot: RadioSnapshot, motion: MotionReading): EngineUpdate {
        val now = snapshot.timeMillis
        belief.predict(now, motion.state)
        val evidence = EvidenceBuilder.build(snapshot, knowledge, config, nextStation())
        belief.update(evidence, trips.pathStations())

        val top = belief.top(3)
        val (topId, topP) = top.firstOrNull() ?: (null to 0.0)
        val events = mutableListOf<EngineEvent>()

        if (topId != null && topP >= config.arrivalMinProbability && !evidence.isEmpty) {
            if (topId == candidate) {
                candidateScore += if (motion.state == MotionState.STILL) 2 else 1
            } else {
                candidate = topId
                candidateScore = if (motion.state == MotionState.STILL) 2 else 1
            }
            if (candidateScore >= config.arrivalConfirmScans && topId != current) {
                events += arrive(topId)
            }
        } else {
            // "Consecutive" means consecutive: an unsure or empty scan breaks the streak.
            candidate = null
            candidateScore = 0
        }
        if (motion.state == MotionState.MOVING) rejectedConfirm = null

        current?.let { cur ->
            knowledge.platformLine(snapshot, cur)?.let { currentLine = it }
            knowledge.platformRoute(snapshot, cur)?.let { route ->
                currentRoute = route
                network.routes.firstOrNull { it.id == route }?.let { currentLine = it.lineId }
            }
        }
        wrongPlatform()?.let { events += it }

        val stillFor = if (motion.state == MotionState.STILL) now - motion.sinceMillis else 0L
        val confirm = topId?.takeIf {
            hasCellData && stillFor >= config.confirmAfterStillMillis &&
                topP in config.confirmMinProbability..<config.arrivalMinProbability &&
                it != current && it != rejectedConfirm
        }

        last = Estimate(
            timeMillis = now,
            stationId = current,
            probability = current?.let(belief::probabilityOf) ?: topP,
            previousStationId = previous,
            nextStationId = nextStation(),
            candidates = top.map { (id, p) -> Candidate(id, p) },
            motion = motion.state,
            knownServing = evidence.knownServing,
            unknownServing = evidence.unknownServing,
            trip = trips.progress(),
            confirmStationId = confirm,
            lineId = currentLine,
            routeId = currentRoute,
            travelRouteId = travelRoute(),
            stationStops = current?.let(::stopsHere) ?: true,
        )
        return EngineUpdate(last, events)
    }

    /** The user said "I am at [stationId]" (survey mark or confirm-yes). */
    fun confirmStation(stationId: Int): List<EngineEvent> {
        belief.pin(stationId)
        candidate = stationId
        candidateScore = config.arrivalConfirmScans
        if (stationId == current) return emptyList()
        val events = arrive(stationId)
        last = last.copy(stationId = current, probability = belief.probabilityOf(stationId),
            previousStationId = previous, nextStationId = nextStation(), trip = trips.progress(), confirmStationId = null,
            travelRouteId = travelRoute())
        return events
    }

    /** The user answered "no" to "are you at [stationId]?". */
    fun rejectStation(stationId: Int) {
        rejectedConfirm = stationId
        last = last.copy(confirmStationId = null)
    }

    /** The user said a detected arrival was wrong: forget it. */
    fun rejectArrival(stationId: Int) {
        rejectStation(stationId)
        belief.suppress(stationId)
        if (current == stationId) {
            current = previous
            candidate = null
            candidateScore = 0
        }
        last = last.copy(stationId = current, probability = current?.let(belief::probabilityOf) ?: 0.0,
            nextStationId = nextStation())
    }

    /** Starts following [trip]; a chosen origin pins the current station (may emit Arrived). */
    fun startTrip(trip: Trip): List<EngineEvent> {
        val events = trip.originId?.takeIf { it != current }?.let(::confirmStation).orEmpty()
        trips.start(trip, current)
        last = last.copy(trip = trips.progress(), nextStationId = nextStation())
        return events
    }

    fun clearTrip() {
        trips.clear()
        last = last.copy(trip = null, nextStationId = nextStation())
    }

    fun currentEstimate(): Estimate = last

    private fun arrive(stationId: Int): List<EngineEvent> {
        if (current != null && current != stationId) previous = current
        // A new station: keep the line only if it runs through here (re-read from the cells next scan).
        if (currentLine != null && network.linesOf(stationId).none { it.id == currentLine }) currentLine = null
        // The direction belongs to one platform: re-read it from the cells at every station.
        currentRoute = null
        current = stationId
        val tripEvents = trips.onArrived(stationId)
        val events = mutableListOf<EngineEvent>()
        tripEvents.filterIsInstance<TripEvent.OffRoute>().forEach {
            events += EngineEvent.OffRoute(it.stationId, it.expectedNextId, it.wrongDirection)
        }
        events += EngineEvent.Arrived(stationId, nextStation(), trips.progress(), stopsHere(stationId))
        tripEvents.forEach {
            when (it) {
                is TripEvent.PreAlarm -> events += EngineEvent.PreAlarm(it.destinationId, it.stopsLeft)
                is TripEvent.DestinationReached -> events += EngineEvent.DestinationReached(it.destinationId)
                is TripEvent.OffRoute -> Unit
            }
        }
        return events
    }

    /** The route we travel on: the platform's direction, else the one from previous to current. */
    fun travelRoute(): String? {
        currentRoute?.let { return it }
        val cur = current ?: return null
        val prev = previous ?: return null
        return network.routes.firstOrNull { r ->
            val i = r.stationIds.indexOf(prev)
            val j = r.stationIds.indexOf(cur)
            i >= 0 && j > i && r.stationIds.subList(i + 1, j).all { it in r.passStationIds } &&
                (currentLine == null || r.lineId == currentLine)
        }?.id
    }

    /**
     * On a trip, standing on the platform of the right line but the opposite direction:
     * warn before boarding. Only when the plan's next leg uses this line (not while walking
     * to a transfer) and only once per platform.
     */
    private fun wrongPlatform(): EngineEvent.OffRoute? {
        val cur = current ?: return null
        val routeId = currentRoute ?: return null
        val progress = trips.progress() ?: return null
        val planNext = progress.nextStationId ?: return null
        val nextLeg = progress.plan.getOrNull(1)?.lineId ?: return null
        val route = network.routes.firstOrNull { it.id == routeId } ?: return null
        if (route.lineId != nextLeg || warnedPlatform == cur to routeId) return null
        val i = route.stationIds.indexOf(cur)
        val routeNext = route.stationIds.drop(i + 1).firstOrNull { it !in route.passStationIds }
        if (i < 0 || routeNext == null || routeNext == planNext) return null
        warnedPlatform = cur to routeId
        return EngineEvent.OffRoute(cur, planNext, wrongDirection = true)
    }

    private fun stopsHere(stationId: Int): Boolean =
        network.isStop(currentLine?.takeIf { l -> network.linesOf(stationId).any { it.id == l } }, stationId)

    /**
     * Planned next stop, else the next stop in the direction previous -> current, on the
     * platform's line when known. Stations trains pass are skipped.
     */
    private fun nextStation(): Int? {
        trips.progress()?.nextStationId?.let { return it }
        val cur = current ?: return null
        // The platform's own direction is the most direct answer.
        currentRoute?.let { id -> network.routes.firstOrNull { it.id == id } }?.let { r ->
            val i = r.stationIds.indexOf(cur)
            if (i >= 0) r.stationIds.drop(i + 1).firstOrNull { it !in r.passStationIds }?.let { return it }
        }
        val prev = previous
        val routes = network.routes.filter { r -> cur in r.stationIds && (currentLine == null || r.lineId == currentLine) }
        val candidates = routes.mapNotNull { r ->
            val ids = r.stationIds
            val i = ids.indexOf(cur)
            if (prev != null) {
                val p = ids.indexOf(prev)
                // prev must be the previous stop on this route (only passed stations in between)
                if (p !in 0 until i || ids.subList(p + 1, i).any { it !in r.passStationIds }) return@mapNotNull null
            }
            ids.drop(i + 1).firstOrNull { it !in r.passStationIds }
        }.distinct()
        // Without a previous station only an unambiguous answer helps (e.g. at a terminus).
        return candidates.singleOrNull()
    }
}
