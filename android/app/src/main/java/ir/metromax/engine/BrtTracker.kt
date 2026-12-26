package ir.metromax.engine

import ir.metromax.engine.detection.GpsQuality
import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import ir.metromax.model.Station
import ir.metromax.model.PlannedStop
import ir.metromax.model.distanceM

/** Tuning of the BRT ride (owner, Dec 2026). */
data class BrtConfig(
    /** A fix older or rougher than this says nothing. */
    val maxAgeMillis: Long = 10_000,
    val maxAccuracyM: Float = 100f,
    /** [approachProbability] at this distance from the next stop, rising to 1 at [arriveM]. */
    val approachM: Double = 400.0,
    val arriveM: Double = 300.0,
    /** Approach confidence alone cannot prove arrival. */
    val stopRadiusM: Double = 50.0,
    val approachProbability: Double = 0.8,
    /** The next stop is judged only once the bus is this much nearer to it than to the one it left. */
    val leftMarginM: Double = 20.0,
    /** After a gap (no GPS) a stop up to [lookAhead] further on is taken when the bus is this close to it. */
    val skipM: Double = 150.0,
    val lookAhead: Int = 3,
    /** Without a chosen origin the trip starts at the stop within this of the first fix. */
    val originSearchM: Double = 400.0,
)

/**
 * Follows a BRT trip by the GPS alone (no cells): of the planned stops only the next one is looked for, once the bus
 * has left the current one; it is 80 % at 400 m and announced at the stop. Speaks the metro engine's language
 * ([Estimate], [EngineEvent], [TripTracker]), so alarms, notices and the trip screen need nothing of their own.
 * Stops without a position are passed over (positions are never invented). Pure: no Android.
 */
class BrtTracker(
    private val network: MetroNetwork,
    private val positions: Map<Int, Pair<Double, Double>>,
    private val config: BrtConfig = BrtConfig(),
    private val plannedStops: List<Int> = emptyList(),
) {
    private val movement = BusProgress()
    private val trips = TripTracker(network, plannedStops)
    private var trip: Trip? = null
    private var current: Int? = null
    private var walkingTo: Int? = null
    private var transferFrom: Station? = null
    private var firstBusFix: Long? = null
    val awaitingBus: Boolean get() = transferFrom != null
    private val platform = PlatformApproach()
    private var warned: Int? = null
    private var previous: Int? = null
    private var arrivedAt = 0L
    private var last = Estimate.Empty.copy(source = PositionSource.GPS)

    /** A chosen origin seeds the trip silently. With an automatic origin, the first observed stop is announced. */
    fun startTrip(trip: Trip, transferFrom: Station? = null, walking: Boolean = false) {
        movement.reset()
        this.transferFrom = transferFrom
        firstBusFix = null
        this.trip = trip
        platform.reset()
        warned = null
        previous = null
        arrivedAt = 0L
        val chosen = trip.originId?.takeIf { it in network.stationById && it != trip.destinationId }
        // A geographic start has no origin id; the first planned stop still seeds the route, never the presence.
        val board = chosen ?: plannedStops.firstOrNull()
            ?.takeIf { it in network.stationById && it != trip.destinationId }
        current = chosen
        trips.start(trip, board)
        walkingTo = board?.takeIf { walking && it in positions }
        if (walkingTo != null) current = null
        last = estimate(0, null, MotionState.UNKNOWN)
    }

    fun currentEstimate(): Estimate = last

    fun onFix(fix: GpsFix?, now: Long): EngineUpdate {
        val quality = GpsQuality.of(fix, now)
        val usable = fix != null && quality.approach && now - fix.timeMillis in 0..config.maxAgeMillis &&
                fix.accuracyM in 0f..config.maxAccuracyM
        // A dropout or a jammed receiver: the last stop is held and nothing is announced.
        if (!usable) firstBusFix = null
        if (!usable) return EngineUpdate(estimate(now, null, MotionState.UNKNOWN).also {
            last = it
        }, emptyList())
        // A stray fix off a mapped hop must not become the baseline for the next legitimate fix.
        // Observe the approach before changing state so a teleported fix cannot end the walk.
        val wasWalking = walkingTo != null
        walkingTo?.let { target ->
            if (!movement.observe(fix, true)) return EngineUpdate(last, emptyList())
            if (!leftWalk(fix, target, quality.arrival, quality.approach)) return EngineUpdate(last, emptyList())
            walkingTo = null
            // A missed platform fix must not freeze the ride: once the bus has left, follow from the boarding stop
            // without announcing a stop the GPS never actually reached.
            if (current == null && distance(fix, target) > config.stopRadiusM &&
                plannedStops.none { it in positions && distance(fix, it) <= config.stopRadiusM }
            ) {
                current = target
                trip?.let { trips.start(it, target) }
            }
        }
        val expected = trips.progress()?.plan?.getOrNull(1)
        val origin = current
        val onHop = origin == null || expected == null || awaitingBus ||
            network.onCourse(origin, expected.stationId, expected.lineId, fix)
        if (!wasWalking && !movement.observe(fix, onHop)) return EngineUpdate(last, emptyList())
        if (awaitingBus && (!quality.arrival || !reachedBus(fix))) return EngineUpdate(last, emptyList())
        transferFrom = null
        val motion =
            fix.speedMps?.let { if (it < STANDING_MPS) MotionState.STILL else MotionState.MOVING }
                ?: MotionState.UNKNOWN
        val events = mutableListOf<EngineEvent>()
        if (current == null && quality.arrival) {
            locate(fix)
            current?.let { station ->
                arrivedAt = now
                events += EngineEvent.Arrived(
                    station,
                    trips.progress()?.nextStationId,
                    trips.progress()
                )
            }
        }
        var approach: Candidate? = null
        var warning: Int? = null
        val here = current
        val ahead = trips.progress()?.plan.orEmpty().drop(1)
            .filter { it.stationId in positions && network.isStop(it.lineId, it.stationId) }
        if (here != null && ahead.isNotEmpty()) {
            val next = ahead.first()
            val toNext = distance(fix, next.stationId)
            val from = distance(fix, here)
            val departed = here !in positions || from > DEPARTURE_M + fix.accuracyM
            val remaining = network.remaining(here, next.stationId, next.lineId, fix, toNext)
            val forward = movement.forward(remaining, fix.accuracyM)
            val left = departed && toNext + config.leftMarginM < from
            val near = forward && departed && remaining <= config.approachM
            val passed = movement.passed(fix, positions.getValue(next.stationId), from,
                quality.recovery && left && remaining <= config.approachM) && warned == next.stationId
            val stopped = near && left && quality.arrival && platform.reached(next.stationId, toNext, fix)
            val recovery = if (movement.recovering() && quality.recovery && departed &&
                toNext > config.stopRadiusM) recoveryTarget(fix, ahead, toNext) else null
            if (recovery != null) {
                events += arrive(recovery, now)
            } else if (passed || near && left && quality.arrival &&
                (stopped || remaining <= config.stopRadiusM)) {
                events += arrive(next.stationId, now)
            } else if (near) {
                approach = Candidate(next.stationId, probability(remaining))
                if (warned != next.stationId) {
                    warning = next.stationId
                    warned = warning
                }
            }
        }
        last = estimate(now, approach, motion)
        return EngineUpdate(last, events, warning)
    }

    /**
     * A mark on the bus ("I am at this stop"): the trip is placed there at once, announced when it had not been (the
     * metro's engine never hears of it: owner, Dec 2026, a bus stop mark once put the metro trip off its route).
     */
    fun confirmStation(stationId: Int, now: Long): EngineUpdate {
        if (stationId in network.stationById) walkingTo = null
        if (stationId in network.stationById && awaitingBus) {
            transferFrom = null
            last = estimate(now, null, last.motion)
        }
        if (stationId !in network.stationById || stationId == current) return EngineUpdate(
            last,
            emptyList()
        )
        val events = arrive(
            stationId,
            now
        ).map { if (it is EngineEvent.Arrived) it.copy(byUser = true) else it }
        last = estimate(now, null, last.motion)
        return EngineUpdate(last, events)
    }

    /** A transfer notice starts the walk. Only fresh fixes closer to the planned bus than the platform end it. */
    private fun recoveryTarget(fix: GpsFix, ahead: List<PlannedStop>, toNext: Double): Int? {
        var minimumTravel = 0.0
        for (i in 1 until minOf(config.lookAhead, ahead.size)) {
            val from = ahead[i - 1].stationId
            val target = ahead[i]
            val a = positions.getValue(from)
            val b = positions.getValue(target.stationId)
            val span = distanceM(a.first, a.second, b.first, b.second)
            minimumTravel += span
            val direct = distance(fix, target.stationId)
            if (direct + fix.accuracyM >= toNext || direct > config.skipM) continue
            val remaining = network.remaining(from, target.stationId, target.lineId, fix, direct)
            if (remaining > config.skipM || distance(fix, from) > span + fix.accuracyM) continue
            val confirmed = movement.recover(target.stationId, fix, remaining, minimumTravel - remaining)
            return target.stationId.takeIf { confirmed && remaining <= config.stopRadiusM }
        }
        return null
    }

    private fun reachedBus(fix: GpsFix): Boolean {
        val station = transferFrom ?: return true
        val platform = if (station.lat != null && station.lon != null) {
            distanceM(fix.lat, fix.lon, station.lat, station.lon)
        } else Double.MAX_VALUE
        val nearest = plannedStops.take(config.lookAhead).minOfOrNull { distance(fix, it) }
            ?: return false
        if (nearest > config.skipM || nearest + fix.accuracyM >= platform) {
            firstBusFix = null
            return false
        }
        val first = firstBusFix
        if (first == null || fix.timeMillis - first !in 0..config.maxAgeMillis) {
            firstBusFix = fix.timeMillis
            return false
        }
        return fix.timeMillis > first
    }

    /** Probability reaches certainty only inside the arrival radius. */
    internal fun probability(distance: Double): Double = when {
        distance > config.approachM -> 0.0
        distance <= config.arriveM -> 1.0
        else -> config.approachProbability +
                (1.0 - config.approachProbability) * (config.approachM - distance) / (config.approachM - config.arriveM)
    }

    /**
     * Walking ends at the boarding stop, or once the bus has left it for a later planned stop.
     * Arrival still needs a precise fix; a weak fix may only release a stuck walk, never announce a stop.
     */
    private fun leftWalk(fix: GpsFix, target: Int, arrival: Boolean, approach: Boolean): Boolean {
        if (!approach) return false
        // A weak fix may end the wait once the bus has left, but it cannot announce a stop.
        if (arrival && distance(fix, target) <= config.stopRadiusM) return true
        val later = plannedStops.dropWhile { it != target }.drop(1).filter { it in positions }
        val reached = later.firstOrNull { arrival && distance(fix, it) <= config.stopRadiusM }
        if (reached != null) return distance(fix, reached) + config.leftMarginM < distance(fix, target)
        val nearestLater = later.minByOrNull { distance(fix, it) } ?: return false
        val toBoard = distance(fix, target)
        return toBoard > DEPARTURE_M + fix.accuracyM &&
            distance(fix, nearestLater) + config.leftMarginM < toBoard
    }

    private fun locate(fix: GpsFix) {
        val trip = trip ?: return
        val candidates = plannedStops.ifEmpty { network.stationById.keys.toList() }
        val nearest = candidates.filter { it in positions && it != trip.destinationId }
            .minByOrNull { distance(fix, it) } ?: return
        val radius = distance(fix, nearest)
        if (radius > minOf(config.originSearchM, config.stopRadiusM) || plannedStops.any {
                it != nearest && distance(fix, it) <= radius + fix.accuracyM
            }) return
        current = nearest
        trips.start(trip, nearest)
    }

    private fun arrive(stationId: Int, now: Long): List<EngineEvent> {
        platform.reset()
        warned = null
        movement.advance()
        previous = current
        current = stationId
        arrivedAt = now
        val tripEvents = trips.onArrived(stationId)
        val events = mutableListOf<EngineEvent>(
            EngineEvent.Arrived(stationId, trips.progress()?.nextStationId, trips.progress()),
        )
        tripEvents.forEach {
            when (it) {
                is TripEvent.PreAlarm -> events += EngineEvent.PreAlarm(
                    it.destinationId,
                    it.stopsLeft
                )

                is TripEvent.DestinationReached -> events += EngineEvent.DestinationReached(it.destinationId)
                is TripEvent.OffRoute -> Unit
            }
        }
        return events
    }

    private fun distance(fix: GpsFix, stationId: Int): Double =
        positions[stationId]?.let { (lat, lon) -> distanceM(fix.lat, fix.lon, lat, lon) }
            ?: Double.MAX_VALUE

    private fun estimate(now: Long, approach: Candidate?, motion: MotionState): Estimate {
        val progress = trips.progress()
        val here = current
        return Estimate(
            timeMillis = now,
            stationId = transferFrom?.id ?: here,
            probability = if (here != null) 1.0 else 0.0,
            previousStationId = previous,
            nextStationId = progress?.nextStationId,
            candidates = listOfNotNull(approach),
            motion = motion,
            knownServing = 0,
            unknownServing = 0,
            trip = progress,
            confirmStationId = null,
            lineId = progress?.plan?.getOrNull(1)?.lineId.takeUnless { awaitingBus },
            arrivedAtMillis = arrivedAt,
            source = PositionSource.GPS,
            surfaceApproach = approach,
        )
    }

    private companion object {
        const val STANDING_MPS = 1.0f
    }
}
