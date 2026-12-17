package ir.metromax.engine

import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import ir.metromax.model.Station
import ir.metromax.model.distanceM

/** Tuning of the BRT ride (owner, Dec 2026). */
data class BrtConfig(
    /** A fix older or rougher than this says nothing. */
    val maxAgeMillis: Long = 10_000,
    val maxAccuracyM: Float = 100f,
    /** [approachProbability] at this distance from the next stop, rising to 1 at [arriveM]. */
    val approachM: Double = 400.0,
    val arriveM: Double = 300.0,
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
 * has left the current one; it is 80 % at 400 m and announced within 300 m. Speaks the metro engine's language
 * ([Estimate], [EngineEvent], [TripTracker]), so alarms, notices and the trip screen need nothing of their own.
 * Stops without a position are passed over (positions are never invented). Pure: no Android.
 */
class BrtTracker(
    private val network: MetroNetwork,
    private val positions: Map<Int, Pair<Double, Double>>,
    private val config: BrtConfig = BrtConfig(),
    private val plannedStops: List<Int> = emptyList(),
) {
    private val trips = TripTracker(network)
    private var trip: Trip? = null
    private var current: Int? = null
    private var transferFrom: Station? = null
    private var firstBusFix: Long? = null
    val awaitingBus: Boolean get() = transferFrom != null
    private val platform = PlatformApproach()
    private var warned: Int? = null
    private var previous: Int? = null
    private var arrivedAt = 0L
    private var last = Estimate.Empty.copy(source = PositionSource.GPS)

    /** A chosen origin seeds the trip silently. With an automatic origin, the first observed stop is announced. */
    fun startTrip(trip: Trip, transferFrom: Station? = null) {
        this.transferFrom = transferFrom
        firstBusFix = null
        this.trip = trip
        platform.reset()
        warned = null
        previous = null
        arrivedAt = 0L
        current = trip.originId?.takeIf { it in network.stationById && it != trip.destinationId }
        trips.start(trip, current)
        last = estimate(0, null, MotionState.UNKNOWN)
    }

    fun currentEstimate(): Estimate = last

    fun onFix(fix: GpsFix?, now: Long): EngineUpdate {
        val usable = fix != null && now - fix.timeMillis in 0..config.maxAgeMillis &&
                fix.accuracyM in 0f..config.maxAccuracyM
        // A dropout or a jammed receiver: the last stop is held and nothing is announced.
        if (!usable) firstBusFix = null
        if (!usable) return EngineUpdate(estimate(now, null, MotionState.UNKNOWN).also {
            last = it
        }, emptyList())
        if (awaitingBus && !reachedBus(fix)) return EngineUpdate(last, emptyList())
        transferFrom = null
        val motion =
            fix.speedMps?.let { if (it < STANDING_MPS) MotionState.STILL else MotionState.MOVING }
                ?: MotionState.UNKNOWN
        val events = mutableListOf<EngineEvent>()
        if (current == null) {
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
            // After a gap the bus may be past the next stop already.
            val passed = ahead.take(config.lookAhead).drop(1)
                .lastOrNull {
                    distance(fix, it.stationId) <= config.skipM && distance(
                        fix,
                        it.stationId
                    ) < toNext
                }
            val target = passed ?: next
            val d = distance(fix, target.stationId)
            // Stops can be nearer each other than 300 m: judged only once the bus is on its way to the next one.
            val left = here !in positions || d + config.leftMarginM < distance(fix, here)
            val departed = here !in positions || distance(fix, here) > DEPARTURE_M + fix.accuracyM
            val aligned = d <= config.approachM && network.onCourse(here, next.stationId, next.lineId, fix)
            val stopped = passed == null && aligned && left && platform.reached(next.stationId, d, fix)
            val p = probability(d)
            if (stopped || left && p >= 1.0 && (passed != null || aligned)) {
                events += arrive(target.stationId, now)
            } else if (passed == null && departed && aligned && p > 0.0) {
                approach = Candidate(next.stationId, p)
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

    private fun locate(fix: GpsFix) {
        val trip = trip ?: return
        val candidates = plannedStops.ifEmpty { network.stationById.keys.toList() }
        val nearest = candidates.filter { it in positions && it != trip.destinationId }
            .minByOrNull { distance(fix, it) } ?: return
        if (distance(fix, nearest) > config.originSearchM) return
        current = nearest
        trips.start(trip, nearest)
    }

    private fun arrive(stationId: Int, now: Long): List<EngineEvent> {
        platform.reset()
        warned = null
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
