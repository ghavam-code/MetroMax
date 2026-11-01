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
) {
    companion object {
        val Empty = Estimate(0, null, 0.0, null, null, emptyList(), MotionState.UNKNOWN, 0, 0, null, null)
    }
}

sealed interface EngineEvent {
    data class Arrived(val stationId: Int, val nextStationId: Int?, val trip: TripProgress?) : EngineEvent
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
    private var candidate: Int? = null
    private var candidateScore = 0
    /** Station the user just answered "no" to; not asked again until the train moves. */
    private var rejectedConfirm: Int? = null
    private var last: Estimate = Estimate.Empty

    val hasCellData: Boolean get() = !knowledge.isEmpty

    fun onScan(snapshot: RadioSnapshot, motion: MotionReading): EngineUpdate {
        val now = snapshot.timeMillis
        belief.predict(now, motion.state)
        val evidence = EvidenceBuilder.build(snapshot, knowledge, config)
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
        last = last.copy(stationId = current, previousStationId = previous, nextStationId = nextStation(),
            trip = trips.progress(), confirmStationId = null)
        return events
    }

    /** The user answered "no" to "are you at [stationId]?". */
    fun rejectStation(stationId: Int) {
        rejectedConfirm = stationId
        last = last.copy(confirmStationId = null)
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
        current = stationId
        val tripEvents = trips.onArrived(stationId)
        val events = mutableListOf<EngineEvent>(EngineEvent.Arrived(stationId, nextStation(), trips.progress()))
        tripEvents.forEach {
            events += when (it) {
                is TripEvent.PreAlarm -> EngineEvent.PreAlarm(it.destinationId, it.stopsLeft)
                is TripEvent.DestinationReached -> EngineEvent.DestinationReached(it.destinationId)
            }
        }
        return events
    }

    /** Planned next stop, else continue in the direction previous -> current. */
    private fun nextStation(): Int? {
        trips.progress()?.nextStationId?.let { return it }
        val cur = current ?: return null
        val prev = previous ?: return null
        for (route in network.routes) {
            val ids = route.stationIds
            for (i in 0 until ids.size - 1) {
                if (ids[i] == prev && ids.getOrNull(i + 1) == cur) return ids.getOrNull(i + 2)
            }
        }
        return null
    }
}
