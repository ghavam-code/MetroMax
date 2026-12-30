package ir.metromax.planner

import ir.metromax.engine.TripLeg
import ir.metromax.model.AppLanguage
import ir.metromax.model.BrtPlatforms
import ir.metromax.model.DisplayNames
import ir.metromax.model.MetroNetwork
import ir.metromax.model.PlaceKind
import ir.metromax.model.TransitMode
import ir.metromax.model.distanceM
import ir.metromax.schedule.LineTiming
import java.util.PriorityQueue

/** A place to start from or get to: a station, or any point (a shared link, the user's position). */
data class Place(
    val name: String,
    val lat: Double,
    val lon: Double,
    val stationId: Int? = null,
    val kind: PlaceKind = if (stationId == null) PlaceKind.POINT else PlaceKind.STATION,
) {
    /** Tracker destination: a logical stop keeps its id; a point uses the planned platform. */
    fun trackedDestination(plannedId: Int): Pair<Int, PlaceKind> = when (kind) {
        PlaceKind.LOGICAL -> (stationId ?: plannedId) to PlaceKind.LOGICAL
        PlaceKind.PLATFORM, PlaceKind.STATION -> (stationId ?: plannedId) to kind
        PlaceKind.POINT -> plannedId to
            if (BrtPlatforms.isPlatform(plannedId)) PlaceKind.PLATFORM else PlaceKind.STATION
    }
}

/** One stretch of a planned way: on foot, or on one line from a station to another. */
sealed interface Leg {
    val seconds: Int

    data class Walk(val from: String, val to: String, val meters: Int, override val seconds: Int) :
        Leg

    /** [stations] from where it is boarded to where it is left; [waitSeconds] is the expected wait for it. */
    data class Ride(
        val lineId: String,
        val stations: List<Int>,
        val waitSeconds: Int,
        val rideSeconds: Int
    ) : Leg {
        override val seconds: Int get() = waitSeconds + rideSeconds
        val stops: Int get() = stations.size - 1
    }
}

data class PlannedWay(val legs: List<Leg>) {
    val seconds: Int get() = legs.sumOf { it.seconds }
    val rides: List<Leg.Ride> get() = legs.filterIsInstance<Leg.Ride>()

    /**
     * The first stretch of the way that is the metro alone: its first ride and every metro ride that follows with no
     * walk or bus between (a change of line is part of it). The tracking follows this stretch; the rest of the way
     * (a walk, the BRT, a second metro stretch) is shown in the plan. Null when the way has no metro ride.
     */
    fun metroPart(isMetro: (String) -> Boolean): MetroPart? {
        val start = legs.indexOfFirst { it is Leg.Ride && isMetro(it.lineId) && it.stops > 0 }
        if (start < 0) return null
        var end = start
        while (end + 1 < legs.size) {
            val next = legs[end + 1]
            if (next is Leg.Ride && isMetro(next.lineId) && next.stops > 0) end++ else break
        }
        val first = legs[start] as Leg.Ride
        val last = legs[end] as Leg.Ride
        return MetroPart(
            first.stations.first(),
            last.stations.last(),
            legs.subList(start, end + 1).filterIsInstance<Leg.Ride>()
        )
    }
}

/**
 * The way as legs a trip can follow (owner, Dec 2026: bus and metro alike): the rides of one mode that follow each other
 * with no walk between make one leg (a change of line inside it); a walk, or the other mode, starts the next. Empty when
 * the way has fewer than two legs or a ride of another mode (nothing mixed to follow).
 */
fun PlannedWay.tripLegs(modeOf: (String) -> TransitMode?): List<TripLeg> {
    val legs = mutableListOf<TripLeg>()
    var mode: TransitMode? = null
    var stations = mutableListOf<Int>()
    var joined = false
    fun close() {
        if (stations.size >= 2) legs += TripLeg(mode!!, stations.toList()); stations =
            mutableListOf(); mode = null
    }
    for (leg in this.legs) when (leg) {
        is Leg.Walk -> {
            close(); joined = false
        }

        is Leg.Ride -> {
            if (leg.stops <= 0) continue
            val m = modeOf(leg.lineId) ?: return emptyList()
            if (m != TransitMode.METRO && m != TransitMode.BRT) return emptyList()
            if (m != mode || !joined) close()
            mode = m
            stations.addAll(if (stations.lastOrNull() == leg.stations.first()) leg.stations.drop(1) else leg.stations)
            joined = true
        }
    }
    close()
    return if (legs.size >= 2 && legs.any { it.mode == TransitMode.BRT } && legs.any { it.mode == TransitMode.METRO }) legs else emptyList()
}

/** A metro-only stretch of a way: where it starts and ends, and its rides (more than one when the line changes). */
data class MetroPart(val from: Int, val to: Int, val rides: List<Leg.Ride>)

/** Everything that tunes the estimate in one place. */
data class PlannerConfig(
    /** Walking pace: 4.5 km/h. */
    val walkMps: Double = 1.25,
    /** From a free point to a stop: nearest stops of each mode within this reach, at most [accessPerMode] each. */
    val accessReachM: Double = 3_000.0,
    val accessPerMode: Int = 4,
    /** Two stops this close are a walk apart (metro station to BRT stop, a transfer on foot). */
    val linkM: Double = 450.0,
    /** Metro: average wait for a train (half a headway) and time per station, stop included. */
    val metroWaitS: Int = 150,
    val metroHopS: Int = 135,
    /** Getting off and walking to the next platform or stop. */
    val alightS: Int = 45,
    val defaultBrtWaitS: Int = 300,
    val defaultBrtHopS: Int = 120,
)

/**
 * Finds the quickest way between two places over the metro and the BRT together, walking
 * between them where they come close: from a free point the nearest stops of each mode are
 * the ways in and out, between stops it rides, changes line at an interchange or walks to a
 * stop of the other mode. Time only (no timetable): waits are half a headway, a ride is its
 * average time per station. Pure Kotlin.
 */
class TripPlanner(
    private val network: MetroNetwork,
    private val lineTimes: Map<String, LineTiming> = emptyMap(),
    private val config: PlannerConfig = PlannerConfig(),
    private val language: AppLanguage = AppLanguage.Default,
    private val unknownStation: String = "",
) {
    private val located = network.stations.filter { it.lat != null && it.lon != null }

    /** line -> station -> the next stations of that line (both directions). */
    private val rideEdges: Map<String, Map<Int, List<Int>>> =
        network.routes.groupBy { it.lineId }.mapValues { (_, routes) ->
            val next = HashMap<Int, MutableSet<Int>>()
            routes.forEach { r ->
                r.stopIds.zipWithNext { a, b ->
                    next.getOrPut(a) { linkedSetOf() }.add(b)
                }
            }
            next.mapValues { it.value.toList() }
        }

    /** station -> stations within [PlannerConfig.linkM] on foot (not those the same line already connects). */
    private val walkLinks: Map<Int, List<WalkHop>> by lazy {
        val out = HashMap<Int, MutableList<WalkHop>>()
        val platforms = network.routes.asSequence().filter {
            network.lineById[it.lineId]?.mode == TransitMode.BRT &&
                (it.id.endsWith(":B") || it.id.endsWith(":R"))
        }.flatMap { it.stationIds }.toHashSet()
        val stops = located.filter { it.id !in platforms }
        for (i in stops.indices) for (j in i + 1 until stops.size) {
            val a = stops[i]
            val b = stops[j]
            val d = distanceM(a.lat!!, a.lon!!, b.lat!!, b.lon!!)
            if (d > config.linkM) continue
            val shared =
                network.linesOf(a.id).any { l -> network.linesOf(b.id).any { it.id == l.id } }
            if (shared) continue
            val metres = d.toInt()
            val seconds = walkSeconds(metres)
            out.getOrPut(a.id) { mutableListOf() }.add(WalkHop(b.id, metres, seconds))
            out.getOrPut(b.id) { mutableListOf() }.add(WalkHop(a.id, metres, seconds))
        }
        // Each reviewed transfer direction is added on its own, independent of station order.
        for (row in PlatformWalks.transfers()) {
            // linkM bounds inferred proximity edges. Reviewed walks have their own measured or estimated cost.
            val metres = row.walkM.toInt()
            val seconds = if (row.walkS > 0) row.walkS else walkSeconds(metres)
            if (row.exit) out.getOrPut(row.metroId) { mutableListOf() }
                .add(WalkHop(row.platformId, metres, seconds))
            if (row.enter) out.getOrPut(row.platformId) { mutableListOf() }
                .add(WalkHop(row.metroId, metres, seconds))
        }
        out
    }

    private data class WalkHop(val other: Int, val meters: Int, val seconds: Int)
    private data class State(val station: Int, val line: String?)
    private enum class Kind { BOARD, RIDE, ALIGHT, WALK }
    private class Edge(val to: State, val cost: Int, val kind: Kind, val meters: Int = 0)

    /** Mode-restricted searches allow walking at either end without boarding another network. */
    fun plan(
        from: Place, to: Place, nowS: Int,
        only: TransitMode? = null, boardHere: Boolean = false,
    ): PlannedWay? {
        val entry = access(from)
        val exit = access(to)
        if (entry.isEmpty() || exit.isEmpty()) return null

        val order = compareBy<Pair<Int, Int>>({ it.first }, { it.second })
        val best = HashMap<State, Pair<Int, Int>>()
        val prev = HashMap<State, Pair<State, Edge>>()
        val queue =
            PriorityQueue<Pair<Pair<Int, Int>, State>>(INITIAL_QUEUE, compareBy(order) { it.first })
        for ((station, meters) in entry) {
            val s = State(station, null)
            val cost = walkSeconds(meters) to 0
            best[s] = cost
            queue += cost to s
        }
        var goal: State? = null
        var goalCost = Int.MAX_VALUE to Int.MAX_VALUE
        while (queue.isNotEmpty()) {
            val (cost, state) = queue.poll()!!
            if (cost != best[state] || order.compare(cost, goalCost) >= 0) continue
            if (state.line == null) {
                exit[state.station]?.let { meters ->
                    val total = (cost.first + walkSeconds(meters)) to cost.second
                    if (order.compare(total, goalCost) < 0) {
                        goalCost = total; goal = state
                    }
                }
            }
            for (e in edges(state, nowS)) {
                if (boardHere && state !in prev && e.kind == Kind.WALK) continue
                if (only != null && e.kind == Kind.BOARD && network.lineById[e.to.line]?.mode != only) continue
                val bus =
                    e.kind == Kind.BOARD && network.lineById[e.to.line]?.mode == TransitMode.BRT
                val c = (cost.first + e.cost) to (cost.second + if (bus) 1 else 0)
                val previous = best[e.to]
                if (previous == null || order.compare(c, previous) < 0) {
                    best[e.to] = c
                    prev[e.to] = state to e
                    queue += c to e.to
                }
            }
        }
        val end = goal ?: return null
        return PlannedWay(
            legs(
                from,
                to,
                end,
                entry[firstState(end, prev).station] ?: 0,
                exit[end.station] ?: 0,
                prev
            )
        )
    }

    // ------------------------------------------------------------------ the graph

    private fun edges(s: State, nowS: Int): List<Edge> = buildList {
        if (s.line == null) {
            for (line in network.linesOf(s.station)) {
                wait(line.id, nowS)?.let { add(Edge(State(s.station, line.id), it, Kind.BOARD)) }
            }
            walkLinks[s.station]?.forEach { hop ->
                add(
                    Edge(
                        State(hop.other, null),
                        hop.seconds,
                        Kind.WALK,
                        hop.meters
                    )
                )
            }
        } else {
            rideEdges[s.line]?.get(s.station)
                ?.forEach { next -> add(Edge(State(next, s.line), hop(s.line), Kind.RIDE)) }
            add(Edge(State(s.station, null), config.alightS, Kind.ALIGHT))
        }
    }

    /** BRT runs all day, with a different night headway. */
    private fun wait(lineId: String, nowS: Int): Int? {
        val timing = lineTimes[lineId]
        return if (network.lineById[lineId]?.mode == TransitMode.BRT) {
            timing?.waitAt(nowS) ?: config.defaultBrtWaitS
        } else config.metroWaitS
    }

    private fun hop(lineId: String): Int =
        if (network.lineById[lineId]?.mode == TransitMode.BRT) lineTimes[lineId]?.hopS
            ?: config.defaultBrtHopS else config.metroHopS

    private fun walkSeconds(meters: Int): Int = (meters / config.walkMps).toInt()

    /** Stops to start from (or end at) and the walk to each: a station itself, else the nearest of each mode. */
    private fun access(p: Place): Map<Int, Int> {
        p.stationId?.let { id ->
            if (p.kind == PlaceKind.POINT) return@let
            val kind = if (p.kind == PlaceKind.STATION && BrtPlatforms.isPlatform(id)) {
                PlaceKind.PLATFORM
            } else {
                p.kind
            }
            return BrtPlatforms.access(id, kind).associateWith { 0 }.ifEmpty { mapOf(id to 0) }
        }
        val byDistance = located.map { it to distanceM(p.lat, p.lon, it.lat!!, it.lon!!) }
            .filter { it.second <= config.accessReachM }
        return TransitMode.entries.flatMap { mode ->
            byDistance.filter { (st, _) -> (if (network.isBrtStation(st.id)) TransitMode.BRT else TransitMode.METRO) == mode }
                .sortedBy { it.second }.take(config.accessPerMode)
        }.associate { (st, d) -> st.id to d.toInt() }
    }

    // ------------------------------------------------------------------ the answer

    private fun firstState(end: State, prev: Map<State, Pair<State, Edge>>): State {
        var s = end
        while (true) s = prev[s]?.first ?: return s
    }

    private fun legs(
        from: Place,
        to: Place,
        end: State,
        entryMeters: Int,
        exitMeters: Int,
        prev: Map<State, Pair<State, Edge>>
    ): List<Leg> {
        val steps = ArrayDeque<Pair<State, Edge>>()
        var s = end
        while (true) {
            val p = prev[s] ?: break; steps.addFirst(p.first to p.second); s = p.first
        }
        val first = s.station
        fun name(id: Int) = network.stationById[id]?.let { DisplayNames.station(it, language, unknownStation) }.orEmpty()
        val out = mutableListOf<Leg>()
        if (entryMeters > 0) out += Leg.Walk(
            from.name,
            name(first),
            entryMeters,
            walkSeconds(entryMeters)
        )
        var i = 0
        while (i < steps.size) {
            val (state, edge) = steps[i]
            when (edge.kind) {
                Kind.WALK -> out += Leg.Walk(
                    name(state.station),
                    name(edge.to.station),
                    edge.meters,
                    edge.cost
                )

                Kind.BOARD -> {
                    val stations = mutableListOf(state.station)
                    var ride = 0
                    var j = i + 1
                    while (j < steps.size && steps[j].second.kind == Kind.RIDE) {
                        stations += steps[j].second.to.station
                        ride += steps[j].second.cost
                        j++
                    }
                    out += Leg.Ride(edge.to.line!!, stations, edge.cost, ride)
                    i = j - 1
                }

                else -> Unit
            }
            i++
        }
        if (exitMeters > 0) out += Leg.Walk(
            name(end.station),
            to.name,
            exitMeters,
            walkSeconds(exitMeters)
        )
        return out
    }
}

/** Starting size of the search queues (PriorityQueue with a comparator and no size exists only from Android 7). */
private const val INITIAL_QUEUE = 64
