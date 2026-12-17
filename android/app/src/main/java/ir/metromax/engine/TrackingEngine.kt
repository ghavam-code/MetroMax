package ir.metromax.engine

import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.distanceM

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
    /** Silent proximity score for the expected ground-level stop; separate from arrival confidence. */
    val surfaceApproach: Candidate? = null,
) {
    companion object {
        val Empty =
            Estimate(0, null, 0.0, null, null, emptyList(), MotionState.UNKNOWN, 0, 0, null, null)
    }
}

sealed interface EngineEvent {
    /** [stops] = false: passing a station under construction (no pop-up for it). */
    /** [previousStopped]: whether the train stood at the station it came from (null = no previous). */
    data class Arrived(
        val stationId: Int,
        val nextStationId: Int?,
        val trip: TripProgress?,
        val stops: Boolean = true,
        val previousStopped: Boolean? = null,
        /** The person said "I am at this station" (a mark): not the engine's own detection. */
        val byUser: Boolean = false,
    ) : EngineEvent

    /** [boarded] = false: still on the platform of the opposite direction (a warning, before boarding). */
    data class OffRoute(
        val stationId: Int,
        val expectedNextId: Int?,
        val wrongDirection: Boolean,
        val boarded: Boolean = true
    ) : EngineEvent

    data class PreAlarm(val destinationId: Int, val stopsLeft: Int) : EngineEvent
    data class DestinationReached(val destinationId: Int) : EngineEvent

    /** Long past the last station on unknown cells and [expectedNextId] has not come: maybe the wrong way. */
    data class Overdue(val fromStationId: Int, val expectedNextId: Int) : EngineEvent
}

data class EngineUpdate(val estimate: Estimate, val events: List<EngineEvent>, val nearStop: Int? = null)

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
    private val guards = RouteGuards(network, config)
    private val surfaceGps = SurfaceGps(network, config)
    private val platform = PlatformApproach()
    private val surfaceStopHold = SurfaceStopHold()

    /** The station the cells were stuck on when the GPS placed the user at the next one (see onScan). */
    private var staleCells: Int? = null
    private var staleSince = 0L
    private var gpsConfirmedStop: Int? = null

    private var current: Int? = null
    private var previous: Int? = null
    private var currentLine: String? = null

    /** Direction of the platform we are on, when its cell tells (side platforms). */
    private var currentRoute: String? = null
    private var candidate: Int? = null
    private var candidateScore = 0.0
    /** Station the user just answered "no" to; not asked again until the train moves. */
    private var rejectedConfirm: Int? = null
    private var arrivedAt = 0L
    private var lastScanAt = 0L
    private val signal = SignalMotion()

    /** This scan's standing / moving (the radio's, or the GPS speed's on BRT). */
    private var motionNow = MotionState.UNKNOWN

    /** Since when [motionNow] has held (GPS speed; the radio keeps its own). */
    private var motionSince = 0L
    private var stoppedHere = false
    private var departedAt = 0L
    private var last: Estimate = Estimate.Empty

    val hasCellData: Boolean get() = !knowledge.isEmpty

    /**
     * The stations a neighbour match may name now: those near the last station reached (see [EngineConfig.neighborReachM]);
     * every station while no station is known, the position is old, or the station has no position.
     */
    private fun reachable(now: Long): (Int) -> Boolean {
        val here = current?.let { network.stationById[it] }
        val lat = here?.lat
        val lon = here?.lon
        if (config.neighborReachM <= 0.0 || lat == null || lon == null || now - arrivedAt > config.neighborReachForMillis) return { true }
        return { id ->
            val s = network.stationById[id]
            val la = s?.lat
            val lo = s?.lon
            // A station without a position cannot be judged: it stays allowed.
            la == null || lo == null || distanceM(lat, lon, la, lo) <= config.neighborReachM
        }
    }

    /** New cell mappings (learned on rides); the belief is kept. */
    fun updateKnowledge(newKnowledge: CellKnowledge) {
        knowledge = newKnowledge
    }

    /**
     * @param fix BRT: a usable fix places the bus (GPS first).
     * @param surfaceFix metro: the phone's fix, given its share at ground-level stations only ([SurfaceGps]).
     * @param cellStations when set (a BRT ride): only these station ids may be taught by cells, so street
     *   cells never move the metro belief; pass the next metro leg's stops for an early mixed handover, or empty
     *   to ignore every street cell.
     */
    fun onScan(
        snapshot: RadioSnapshot,
        fix: GpsFix? = null,
        surfaceFix: GpsFix? = null,
        cellStations: Set<Int>? = null,
    ): EngineUpdate {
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
        else {
            val raw = EvidenceBuilder.build(
                snapshot,
                knowledge,
                config,
                nextStation(),
                current,
                reachable(now)
            )
            if (cellStations == null) raw else raw.keeping(cellStations)
        }
        belief.update(evidence, trips.pathStations())
        // Ground-level platforms: the GPS's opinion mixed with the cells' (SurfaceGps); null elsewhere.
        val gpsView = if (located == null) surfaceGps.view(surfaceFix, now, currentLine) else null
        val surfacePositionHeld = surfaceStopHold.update(
            current, motion, now, surfaceFix?.takeIf { surfaceGps.usable(it, now) }?.timeMillis,
            current?.let { gpsView?.atPlatform(it) } == true,
        )
        val expected = nextStation()
        val progress = trips.progress()
        val here = current ?: progress?.plan?.firstOrNull()?.stationId
        val approachLine = currentLine ?: progress?.plan?.getOrNull(1)?.lineId
        val routeStop = if (here != null && expected != null && here != expected &&
            progress?.nextStationId == expected && cellStations == null &&
            network.isSurface(expected, approachLine)
        ) {
            val stop = network.stationById[expected]
            gpsView != null && surfaceFix != null && stop?.lat != null && stop.lon != null &&
                network.onCourse(here, expected, approachLine, surfaceFix) &&
                platform.reached(expected, distanceM(surfaceFix.lat, surfaceFix.lon, stop.lat, stop.lon), surfaceFix)
        } else {
            platform.reset()
            false
        }
        val platformArrival = expected?.takeIf {
            routeStop || current != null && it != current && motion == MotionState.STILL && gpsView?.atPlatform(
                it
            ) == true
        }
        // The cells' station the GPS overruled stays muted until the cells move on past both (or a minute passes).
        val cellsTop = belief.top(1).firstOrNull()?.first
        staleCells?.let {
            if ((cellsTop != it && cellsTop != current) || now - staleSince > STALE_CELLS_MS) staleCells =
                null
        }
        val top = if (platformArrival == null) mixedTop(gpsView).filter { it.first != staleCells }
        else listOf(platformArrival to 1.0)
        val (topId, topP) = top.firstOrNull() ?: (null to 0.0)
        val events = mutableListOf<EngineEvent>()

        // The first station of a tracking is held to a higher bar (see EngineConfig.first*).
        val first = current == null
        val minP = if (first) config.firstMinProbability else config.arrivalMinProbability
        if (topId != null && topP >= minP && (!evidence.isEmpty || gpsView != null)) {
            // No known cell names the leader: while moving it is a tunnel sector of its base station, not the platform.
            val unwitnessed = located == null && config.unwitnessedNeedsStill && (evidence.support[topId] ?: 0) == 0
            // Standing on the same platform must not double the vote of an overlapping sector.
            val step = when {
                gpsView == null && topId in evidence.weakSharedOnly &&
                    !network.isSurface(topId, currentLine) -> SHARED_SCAN_WEIGHT
                motion == MotionState.STILL -> 2.0
                unwitnessed -> 0.0
                else -> 1.0
            }
            if (topId == candidate) {
                candidateScore += step
            } else {
                candidate = topId
                candidateScore = step
            }
            if ((routeStop || candidateScore >= scansNeeded(first, topId, evidence)) && topId != current &&
                canAcceptArrival(topId, motion, evidence, surfacePositionHeld, gpsView)
            ) {
                // Placed by the GPS against the cells (still on the previous station): seat their belief here too, or
                // once the fix is out of reach the cells' stale station would be announced again, backwards.
                if (gpsView != null && cellsTop != null && cellsTop != topId) {
                    staleCells = cellsTop
                    staleSince = now
                    belief.pin(topId)
                }
                events += arrive(topId)
                gpsConfirmedStop = topId.takeIf { topId == platformArrival }
            }
        } else {
            // "Consecutive" means consecutive: an unsure or empty scan breaks the streak.
            candidate = null
            candidateScore = 0.0
        }
        if (motion == MotionState.MOVING) rejectedConfirm = null

        current?.let { cur ->
            knowledge.platformLine(snapshot, cur)?.let { currentLine = it }
            knowledge.platformRoute(snapshot, cur)?.let { route ->
                currentRoute = route
                network.routes.firstOrNull { it.id == route }?.let { currentLine = it.lineId }
            }
        }
        guards.wrongPlatform(current, previous, currentRoute, trips.progress(), snapshot, knowledge)
            ?.let { events += it }
        guards.overdue(now, current, trips.progress()?.nextStationId, evidence, snapshot, knowledge)
            ?.let { events += it }

        val stillFor = if (motion == MotionState.STILL) now - motionStart else 0L
        val confirm = topId?.takeIf {
            hasCellData && stillFor >= config.confirmAfterStillMillis &&
                    topP in config.confirmMinProbability..<config.arrivalMinProbability &&
                    it != current && it != rejectedConfirm
        }

        last = Estimate(
            timeMillis = now,
            stationId = current,
            probability = current?.let { id ->
                if (id == platformArrival || id == gpsConfirmedStop && gpsView?.atPlatform(id) == true) 1.0
                else gpsView?.mix(id, belief.probabilityOf(id)) ?: belief.probabilityOf(id)
            } ?: topP,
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
            surfaceApproach = nextStation()?.let { gpsView?.approach(it) },
        )
        return EngineUpdate(last, events)
    }

    /**
     * Keep a confirmed platform during a brief signal gap and independently verify off-route arrivals.
     *
     * While a stationary platform is held ([SurfaceStopHold]: standing still, the GPS briefly gone) no change is taken:
     * the train has not moved, so cells drifting to another station's sector are wrong. Standing on a ground-level
     * platform the GPS confirms ([SurfaceGps.GpsView.atPlatform]) is independent confirmation of its own: it places a
     * station no known cell names (a city without cells yet, a cell not learnt) and an off-plan one alike.
     */
    private fun canAcceptArrival(
        stationId: Int,
        motion: MotionState,
        evidence: Evidence,
        surfacePositionHeld: Boolean,
        gpsView: SurfaceGps.GpsView?,
    ): Boolean {
        if (surfacePositionHeld) return false
        if (gps != null) return true
        if (motion == MotionState.STILL && gpsView?.atPlatform(stationId) == true) return true
        val witnesses = evidence.support[stationId] ?: 0
        // A station no known cell names, far from where the user is: neighbour codes repeat across the city (the
        // Parand branch's tunnel once "arrived" at line 2's Shahid Madani, 20 stations away).
        val here = current
        if (witnesses == 0 && here != null && hops(
                here,
                stationId,
                MAX_UNWITNESSED_HOPS
            ) > MAX_UNWITNESSED_HOPS
        ) return false
        // Not the station the direction of travel leads to (with a trip: off its plan): the one just behind, the other
        // line's platform at an interchange (Navvab -> Meydan-e Hor, Mahdiyeh -> Helal Ahmar) needs its own cells.
        val expected = nextStation()
        val deviates =
            trips.unexpectedArrival(stationId) || expected != null && stationId != expected &&
                    here != null && stationId in network.neighbors[here].orEmpty()
        if (!deviates) return true
        return witnesses >= OFF_ROUTE_WITNESSES || witnesses > 0 && motion == MotionState.STILL
    }

    /** Stations between [a] and [b] on the network, counted up to [limit] + 1 (more is "far"). */
    private fun hops(a: Int, b: Int, limit: Int): Int {
        if (a == b) return 0
        var frontier = setOf(a)
        val seen = HashSet<Int>().apply { add(a) }
        for (d in 1..limit + 1) {
            val next = HashSet<Int>()
            for (s in frontier) for (n in network.neighbors[s].orEmpty()) if (seen.add(n)) next += n
            if (b in next) return d
            if (next.isEmpty()) break
            frontier = next
        }
        return limit + 1
    }

    /** The three most likely stations: the cells' belief, mixed with the GPS's opinion at a ground-level platform. */
    private fun mixedTop(view: SurfaceGps.GpsView?): List<Pair<Int, Double>> {
        if (view == null) return belief.top(3)
        val ids = belief.top(5).map { it.first } + view.at.keys
        return ids.distinct().map { it to view.mix(it, belief.probabilityOf(it)) }
            .sortedByDescending { it.second }.take(3)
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
    fun confirmStation(stationId: Int): List<EngineEvent> = place(stationId, byUser = true)

    /**
     * The GPS placed the train at [stationId] while a phone call took the phone off the network the cells are read
     * from ([CallGpsFallback], owner Dec 2026): pinned and announced like a mark, but it is the app's own detection
     * (`by_user=false`), so it counts as an arrival of the ride. The cells take over again after the call.
     */
    fun confirmByGps(stationId: Int): List<EngineEvent> = place(stationId, byUser = false)

    /** Independent radio/GPS confirmation must not be stored as a manual survey mark. */
    fun confirmDetected(stationId: Int): List<EngineEvent> = place(stationId, byUser = false)

    private fun place(stationId: Int, byUser: Boolean): List<EngineEvent> {
        belief.pin(stationId)
        candidate = stationId
        candidateScore = config.arrivalConfirmScans.toDouble()
        if (stationId == current) return emptyList()
        val events = arrive(stationId, byUser = byUser)
        gpsConfirmedStop = null
        last = last.copy(
            stationId = current,
            probability = belief.probabilityOf(stationId),
            previousStationId = previous,
            nextStationId = nextStation(),
            trip = trips.progress(),
            confirmStationId = null,
            travelRouteId = travelRoute(),
            arrivedAtMillis = arrivedAt,
            stoppedHere = stoppedHere,
            departedAtMillis = departedAt
        )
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
            candidateScore = 0.0
        }
        last = last.copy(
            stationId = current, probability = current?.let(belief::probabilityOf) ?: 0.0,
            nextStationId = nextStation()
        )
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
        platform.reset()
        trips.start(trip, origin ?: current)
        last = last.copy(
            trip = trips.progress(),
            nextStationId = nextStation(),
            surfaceApproach = null
        )
        return emptyList()
    }

    /** True when the cells place the user at another station too firmly for [originId] to override. */
    fun keepsPositionAgainst(originId: Int): Boolean {
        val cur = current ?: return false
        return cur != originId && belief.probabilityOf(cur) >= config.keepPositionProbability
    }

    fun clearTrip() {
        platform.reset()
        trips.clear()
        last = last.copy(trip = null, nextStationId = nextStation(), surfaceApproach = null)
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
            motion == MotionState.STILL -> {
                stoppedHere = true; departedAt = 0L
            }

            motion == MotionState.MOVING && stoppedHere && departedAt == 0L -> departedAt = now
            motion == MotionState.MOVING && !stoppedHere && departedAt == 0L && arrivedAt > 0 &&
                    now - arrivedAt >= PASS_THROUGH_MS -> departedAt = arrivedAt
        }
    }

    private fun arrive(stationId: Int, byUser: Boolean = false): List<EngineEvent> {
        val previousStopped = current?.takeIf { it != stationId }?.let { stoppedHere }
        stoppedHere = motionNow == MotionState.STILL
        departedAt = 0L
        if (current != null && current != stationId) previous = current
        // A new station: keep the line only if it runs through here (re-read from the cells next scan).
        if (currentLine != null && network.linesOf(stationId)
                .none { it.id == currentLine }
        ) currentLine = null
        // The direction belongs to one platform: re-read it from the cells at every station.
        currentRoute = null
        current = stationId
        arrivedAt = lastScanAt
        guards.onArrived()
        val tripEvents = trips.onArrived(stationId, lastScanAt)
        val events = mutableListOf<EngineEvent>()
        tripEvents.filterIsInstance<TripEvent.OffRoute>().forEach {
            events += EngineEvent.OffRoute(it.stationId, it.expectedNextId, it.wrongDirection)
        }
        events += EngineEvent.Arrived(
            stationId,
            nextStation(),
            trips.progress(),
            stopsHere(stationId),
            previousStopped,
            byUser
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

    private companion object {
        // Two ordinary votes take 16 weak shared scans. Independent evidence resumes normal scoring immediately.
        const val SHARED_SCAN_WEIGHT = 0.125
        const val OFF_ROUTE_WITNESSES = 2
        const val MAX_UNWITNESSED_HOPS = 2

        /** Moving this long after "arrived" without ever standing: the train runs through. */
        const val PASS_THROUGH_MS = 90_000L

        /** How long the cells' station the GPS overruled stays muted at most. */
        const val STALE_CELLS_MS = 60_000L
    }

    private fun stopsHere(stationId: Int): Boolean =
        network.isStop(
            currentLine?.takeIf { l -> network.linesOf(stationId).any { it.id == l } },
            stationId
        )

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
            if (i >= 0) r.stationIds.drop(i + 1).firstOrNull { it !in r.passStationIds }
                ?.let { return it }
        }
        val prev = previous
        val routes =
            network.routes.filter { r -> cur in r.stationIds && (currentLine == null || r.lineId == currentLine) }
        val candidates = routes.mapNotNull { r ->
            val ids = r.stationIds
            val i = ids.indexOf(cur)
            if (prev != null) {
                val p = ids.indexOf(prev)
                // prev must be the previous stop on this route (only passed stations in between)
                if (p !in 0 until i || ids.subList(p + 1, i)
                        .any { it !in r.passStationIds }
                ) return@mapNotNull null
            }
            ids.drop(i + 1).firstOrNull { it !in r.passStationIds }
        }.distinct()
        // Without a previous station only an unambiguous answer helps (e.g. at a terminus).
        return candidates.singleOrNull()
    }
}
