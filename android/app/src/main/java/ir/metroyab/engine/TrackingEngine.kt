package ir.metroyab.engine

import ir.metroyab.model.GpsFix
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.MotionState
import ir.metroyab.model.RadioSnapshot

data class Candidate(val stationId: Int, val probability: Double)

/** What placed the user on this scan. */
enum class PositionSource { CELLS, GPS }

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
    /** When [stationId] was reached (0 = unknown). */
    val arrivedAtMillis: Long = 0,
    /** The train stood at [stationId] (radio steady) since arriving. */
    val stoppedHere: Boolean = false,
    /** When the train left [stationId] (0 = still there, or unknown). */
    val departedAtMillis: Long = 0,
    /** GPS (BRT, sky in view) or the cells (metro, or GPS lost). */
    val source: PositionSource = PositionSource.CELLS,
) {
    companion object {
        val Empty = Estimate(0, null, 0.0, null, null, emptyList(), MotionState.UNKNOWN, 0, 0, null, null)
    }
}

sealed interface EngineEvent {
    /** [stops] = false: passing a station under construction (no pop-up for it). */
    /** [previousStopped]: whether the train stood at the station it came from (null = no previous). */
    data class Arrived(
        val stationId: Int, val nextStationId: Int?, val trip: TripProgress?, val stops: Boolean = true,
        val previousStopped: Boolean? = null,
    ) : EngineEvent
    data class OffRoute(val stationId: Int, val expectedNextId: Int?, val wrongDirection: Boolean) : EngineEvent
    data class PreAlarm(val destinationId: Int, val stopsLeft: Int) : EngineEvent
    data class DestinationReached(val destinationId: Int) : EngineEvent
}

data class EngineUpdate(val estimate: Estimate, val events: List<EngineEvent>)

/**
 * Pure Kotlin, no Android types: radio snapshot in, station estimate + events out. Whether
 * the train moves comes from the radio too ([SignalMotion]), never from the accelerometer.
 * With [gps] (BRT) a usable fix comes first: it places the bus and tells standing from
 * driving; the cells take over only while the fix is missing or too rough.
 * Not thread-safe; the tracking service calls it from one coroutine.
 */
class TrackingEngine(
    private val network: MetroNetwork,
    private var knowledge: CellKnowledge,
    private val config: EngineConfig = EngineConfig(),
    private val gps: GpsPositioning? = null,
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
    private var arrivedAt = 0L
    private var lastScanAt = 0L
    private var lastSnapshot: RadioSnapshot? = null
    private val signal = SignalMotion()
    /** This scan's standing / moving (the radio's, or the GPS speed's on BRT). */
    private var motionNow = MotionState.UNKNOWN
    /** Since when [motionNow] has held (GPS speed; the radio keeps its own). */
    private var motionSince = 0L
    private var stoppedHere = false
    private var departedAt = 0L
    private var last: Estimate = Estimate.Empty

    val hasCellData: Boolean get() = !knowledge.isEmpty

    /** New cell mappings (learned on rides); the belief is kept. */
    fun updateKnowledge(newKnowledge: CellKnowledge) { knowledge = newKnowledge }

    fun onScan(snapshot: RadioSnapshot, fix: GpsFix? = null): EngineUpdate {
        val now = snapshot.timeMillis
        lastScanAt = now
        val radioMotion = signal.update(snapshot)
        val located = fix?.takeIf { gps?.usable(it, now) == true }
        val motion = located?.let { gps?.motion(it) } ?: radioMotion
        if (motion != motionNow) motionSince = now
        motionNow = motion
        // Without GPS the radio's own "since" (it judges over a window), exactly as before BRT.
        val motionStart = if (located == null) signal.sinceMillis else motionSince
        trackStop(now, motion)
        belief.predict(now, motion)
        val evidence = if (located != null) gps!!.evidence(located)
            else EvidenceBuilder.build(snapshot, knowledge, config, nextStation(), current)
        belief.update(evidence, trips.pathStations())

        val top = belief.top(3)
        val (topId, topP) = top.firstOrNull() ?: (null to 0.0)
        val events = mutableListOf<EngineEvent>()

        // The first station of a tracking is held to a higher bar (see EngineConfig.first*).
        val first = current == null
        val minP = if (first) config.firstMinProbability else config.arrivalMinProbability
        if (topId != null && topP >= minP && !evidence.isEmpty) {
            if (topId == candidate) {
                candidateScore += if (motion == MotionState.STILL) 2 else 1
            } else {
                candidate = topId
                candidateScore = if (motion == MotionState.STILL) 2 else 1
            }
            if (candidateScore >= scansNeeded(first, topId, evidence) && topId != current) {
                events += arrive(topId)
            }
        } else {
            // "Consecutive" means consecutive: an unsure or empty scan breaks the streak.
            candidate = null
            candidateScore = 0
        }
        if (motion == MotionState.MOVING) rejectedConfirm = null

        current?.let { cur ->
            knowledge.platformLine(snapshot, cur)?.let { currentLine = it }
            knowledge.platformRoute(snapshot, cur)?.let { route ->
                currentRoute = route
                network.routes.firstOrNull { it.id == route }?.let { currentLine = it.lineId }
            }
        }
        lastSnapshot = snapshot
        wrongPlatform()?.let { events += it }

        val stillFor = if (motion == MotionState.STILL) now - motionStart else 0L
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
            motion = motion,
            knownServing = evidence.knownServing,
            unknownServing = evidence.unknownServing,
            trip = trips.progress(),
            confirmStationId = confirm,
            lineId = currentLine,
            routeId = currentRoute,
            travelRouteId = travelRoute(),
            stationStops = current?.let(::stopsHere) ?: true,
            arrivedAtMillis = arrivedAt,
            stoppedHere = stoppedHere,
            departedAtMillis = departedAt,
            source = if (located != null) PositionSource.GPS else PositionSource.CELLS,
        )
        return EngineUpdate(last, events)
    }

    /**
     * Score the leading station must reach before it is announced. Later stations: a couple of
     * scans. The first one: three scans if two different known cells name it and no other
     * station has as many; with a single witness, a long steady lead; with none, never
     * (the base-station fallback and neighbours alone do not place a first fix).
     */
    private fun scansNeeded(first: Boolean, topId: Int, evidence: Evidence): Int {
        if (!first) return config.arrivalConfirmScans
        val witnesses = evidence.support[topId] ?: 0
        val rival = evidence.support.filterKeys { it != topId }.values.maxOrNull() ?: 0
        return when {
            witnesses > rival && witnesses >= config.firstMinWitnesses -> config.firstConfirmScans
            witnesses > rival && witnesses >= 1 -> config.firstLonelyScore
            else -> Int.MAX_VALUE
        }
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
            travelRouteId = travelRoute(), arrivedAtMillis = arrivedAt, stoppedHere = stoppedHere,
            departedAtMillis = departedAt)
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

    /**
     * Starts following [trip]; a chosen origin pins the current station (may emit Arrived),
     * unless the cells clearly place the user elsewhere: an origin picked earlier (or left
     * over in the form) must not throw a confident position back (Ahang, Nov 2026).
     */
    fun startTrip(trip: Trip): List<EngineEvent> {
        // The origin says where the plan starts, not where the user is (they may still be walking to it): it is never
        // announced as an arrival and never becomes the position. Only the cells place the user, a moment later, with
        // the usual confidence (a pinned origin used to announce "Mahdiyeh" the second the trip started).
        val origin = trip.originId?.takeIf { it != current && !keepsPositionAgainst(it) }
        origin?.let(belief::hint)
        trips.start(trip, origin ?: current)
        last = last.copy(trip = trips.progress(), nextStationId = nextStation())
        return emptyList()
    }

    /** True when the cells place the user at another station too firmly for [originId] to override. */
    fun keepsPositionAgainst(originId: Int): Boolean {
        val cur = current ?: return false
        return cur != originId && belief.probabilityOf(cur) >= config.keepPositionProbability
    }

    fun clearTrip() {
        trips.clear()
        last = last.copy(trip = null, nextStationId = nextStation())
    }

    fun currentEstimate(): Estimate = last

    /**
     * Stop and departure at the current station, from the radio: steady = standing; moving
     * after standing = left. A train that never stood and keeps moving past [PASS_THROUGH_MS]
     * runs through (it left on arrival, for the map).
     */
    private fun trackStop(now: Long, motion: MotionState) {
        if (current == null) return
        when {
            motion == MotionState.STILL -> { stoppedHere = true; departedAt = 0L }
            motion == MotionState.MOVING && stoppedHere && departedAt == 0L -> departedAt = now
            motion == MotionState.MOVING && !stoppedHere && departedAt == 0L && arrivedAt > 0 &&
                now - arrivedAt >= PASS_THROUGH_MS -> departedAt = arrivedAt
        }
    }

    private fun arrive(stationId: Int): List<EngineEvent> {
        val previousStopped = current?.takeIf { it != stationId }?.let { stoppedHere }
        stoppedHere = motionNow == MotionState.STILL
        departedAt = 0L
        if (current != null && current != stationId) previous = current
        // A new station: keep the line only if it runs through here (re-read from the cells next scan).
        if (currentLine != null && network.linesOf(stationId).none { it.id == currentLine }) currentLine = null
        // The direction belongs to one platform: re-read it from the cells at every station.
        currentRoute = null
        current = stationId
        arrivedAt = lastScanAt
        val tripEvents = trips.onArrived(stationId)
        val events = mutableListOf<EngineEvent>()
        tripEvents.filterIsInstance<TripEvent.OffRoute>().forEach {
            events += EngineEvent.OffRoute(it.stationId, it.expectedNextId, it.wrongDirection)
        }
        events += EngineEvent.Arrived(stationId, nextStation(), trips.progress(), stopsHere(stationId), previousStopped)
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
        // Arrived on a train of that line heading for the planned next stop: we are riding in
        // the right direction already, whatever the cell's direction tag says (Molavi, Nov 2026).
        if (arrivedAlong(nextLeg, cur, planNext)) return null
        // One SIM's sector is no proof: the phone may camp on the other platform's cell
        // (17 Shahrivar, Nov 2026, warned "wrong direction" on the right platform). Both SIMs must agree.
        if ((lastSnapshot?.let { knowledge.platformRouteVotes(it, cur, routeId) } ?: 0) < MIN_PLATFORM_VOTES) return null
        val i = route.stationIds.indexOf(cur)
        val routeNext = route.stationIds.drop(i + 1).firstOrNull { it !in route.passStationIds }
        if (i < 0 || routeNext == null || routeNext == planNext) return null
        warnedPlatform = cur to routeId
        return EngineEvent.OffRoute(cur, planNext, wrongDirection = true)
    }

    /** previous -> [cur] -> [next] lie in this order on one direction of [lineId]. */
    private fun arrivedAlong(lineId: String, cur: Int, next: Int): Boolean {
        val prev = previous ?: return false
        return network.routes.any { r ->
            if (r.lineId != lineId) return@any false
            val i = r.stationIds.indexOf(prev)
            val j = r.stationIds.indexOf(cur)
            val k = r.stationIds.indexOf(next)
            i >= 0 && i < j && j < k
        }
    }

    private companion object {
        /** Moving this long after "arrived" without ever standing: the train runs through. */
        const val PASS_THROUGH_MS = 90_000L
        const val MIN_PLATFORM_VOTES = 2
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
