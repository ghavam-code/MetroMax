package ir.metromax.model

import java.util.PriorityQueue

/** How a line is ridden: decides how its stations are detected (cells underground, GPS first above). */
enum class TransitMode { METRO, BRT }

data class Line(
    val id: String,
    val ref: String,
    val nameFa: String,
    val nameEn: String,
    /** ARGB, e.g. 0xFFFF0F04 */
    val color: Long,
    /** The operator's network, e.g. "متروی تهران" or [BRT_NETWORK]. */
    val network: String = "",
) {
    val mode: TransitMode get() = if (network == BRT_NETWORK) TransitMode.BRT else TransitMode.METRO

    companion object {
        /** Network name of Tehran's bus rapid transit (tools/metro_tools/brt.py). */
        const val BRT_NETWORK = "تندروی تهران"
    }
}

data class Station(
    val id: Int,
    val nameFa: String,
    val nameEn: String,
    val lat: Double?,
    val lon: Double?,
    /** Position on the schematic map (in hops, y down); null = not laid out. */
    val mapX: Double? = null,
    val mapY: Double? = null,
    /** Ground-level: GPS helps place the user here. */
    val surface: Boolean = false,
)

/** One direction or branch of a line: an ordered list of stations. */
data class Route(
    val id: String,
    val lineId: String,
    val nameFa: String,
    val nameEn: String,
    val stationIds: List<Int>,
    /** Stations of this route the trains pass without stopping (under construction). */
    val passStationIds: Set<Int> = emptySet(),
    /** Stations whose platform on this route is on the ground (the GPS helps there). */
    val surfaceStationIds: Set<Int> = emptySet(),
) {
    /** The stations where trains of this route actually stop. */
    val stopIds: List<Int> get() = stationIds.filter { it !in passStationIds }
}

/** A drawn track piece of one line between two neighbouring stations; [stationA] < [stationB]. */
data class TrackKey(val lineId: String, val stationA: Int, val stationB: Int)

/** One stop of a planned journey. [lineId] is the line used to reach it (null for the origin). */
data class PlannedStop(val stationId: Int, val lineId: String?, val isTransfer: Boolean)

/** The static metro network: stations, lines, routes and the graph between them. */
class MetroNetwork(
    val lines: List<Line>,
    val stations: List<Station>,
    val routes: List<Route>,
    /** Map-only bend points (schematic hops) between two stations, ordered from stationA to stationB. */
    val trackBends: Map<TrackKey, List<Pair<Double, Double>>> = emptyMap(),
    /** The real course of a hop (latitude, longitude), ordered from stationA to stationB; for the city map. */
    val geoBends: Map<TrackKey, List<Pair<Double, Double>>> = emptyMap(),
    /** Former or extra names that still find the station; never shown as the station name. */
    val searchAliases: Map<Int, List<String>> = emptyMap(),
) {
    val stationById: Map<Int, Station> = stations.associateBy { it.id }
    val lineById: Map<String, Line> = lines.associateBy { it.id }

    /** Undirected neighbours of every station. */
    val neighbors: Map<Int, Set<Int>>

    /** Directed edges (from -> to) with the line that serves them. */
    private val edges: Map<Int, List<Pair<Int, String>>>

    private val linesAtStation: Map<Int, List<Line>>

    /** Stations where no train stops at all (under construction on every line through them). */
    val passOnly: Set<Int>

    init {
        val n = HashMap<Int, MutableSet<Int>>()
        val e = HashMap<Int, MutableSet<Pair<Int, String>>>()
        val l = HashMap<Int, MutableSet<String>>()
        for (route in routes) {
            route.stationIds.forEach { l.getOrPut(it) { linkedSetOf() }.add(route.lineId) }
            route.stationIds.zipWithNext { a, b ->
                n.getOrPut(a) { linkedSetOf() }.add(b)
                n.getOrPut(b) { linkedSetOf() }.add(a)
                e.getOrPut(a) { linkedSetOf() }.add(b to route.lineId)
            }
        }
        neighbors = n
        edges = e.mapValues { it.value.toList() }
        passOnly = l.keys.filterTo(HashSet()) { id ->
            routes.filter { id in it.stationIds }.all { id in it.passStationIds }
        }
        linesAtStation =
            l.mapValues { (_, ids) -> ids.mapNotNull(lineById::get).sortedBy { it.ref } }
    }

    fun linesOf(stationId: Int): List<Line> = linesAtStation[stationId].orEmpty()

    /** A bus-rapid-transit stop (its lines are BRT lines). */
    fun isBrtStation(stationId: Int): Boolean =
        linesOf(stationId).any { it.mode == TransitMode.BRT }

    /**
     * Is the platform of [lineId] at [stationId] on the ground? Where the line is not known, the station: a station
     * with one platform above and one below (Eram-e Sabz) counts as on the ground only for the line that runs there.
     */
    fun isSurface(stationId: Int, lineId: String?): Boolean {
        val station = stationById[stationId] ?: return false
        if (lineId == null) return station.surface
        val onLine = routes.filter { it.lineId == lineId && stationId in it.stationIds }
        return if (onLine.isEmpty()) station.surface else onLine.any { stationId in it.surfaceStationIds }
    }

    /** This network and [closed] lines drawn together (the map only; stations are shared by id). */
    fun withClosed(closed: MetroNetwork) = MetroNetwork(
        lines + closed.lines,
        stations + closed.stations.filter { c -> stations.none { it.id == c.id } },
        routes + closed.routes, trackBends, geoBends,
        searchAliases + closed.searchAliases,
    )

    /** The same network with extra search names attached. */
    fun withSearchAliases(aliases: Map<Int, List<String>>) = MetroNetwork(
        lines, stations, routes, trackBends, geoBends,
        aliases.filterKeys { it in stationById },
    )

    /** The part of the network ridden in [mode]: its lines, their routes and stations. */
    fun subnetwork(mode: TransitMode): MetroNetwork {
        // All of one mode (no BRT in the data): this very network, unchanged.
        if (lines.all { it.mode == mode }) return this
        val ids = lines.filter { it.mode == mode }.mapTo(HashSet()) { it.id }
        return forLines(ids)
    }

    /** Projects just the requested lines for display while preserving their real tracks. */
    fun forLines(ids: Set<String>): MetroNetwork {
        val keep = routes.filter { it.lineId in ids }
        val onRoutes = keep.flatMapTo(HashSet()) { it.stationIds }
        return MetroNetwork(
            lines.filter { it.id in ids },
            stations.filter { it.id in onRoutes },
            keep,
            trackBends.filterKeys { it.lineId in ids },
            geoBends.filterKeys { it.lineId in ids },
            searchAliases.filterKeys { it in onRoutes })
    }

    /** Do trains of [lineId] stop at [stationId]? (null line = any line) */
    fun isStop(lineId: String?, stationId: Int): Boolean =
        if (lineId == null) stationId !in passOnly
        else routes.any { it.lineId == lineId && stationId in it.stationIds && stationId !in it.passStationIds }

    /** The two termini of a line, e.g. "آزادگان ↔ قائم", from its longest route. */
    fun terminiOf(lineId: String): Pair<Station, Station>? {
        val route = routesOfLine(lineId).maxByOrNull { it.stationIds.size } ?: return null
        val a = stationById[route.stationIds.first()] ?: return null
        val b = stationById[route.stationIds.last()] ?: return null
        return a to b
    }

    fun routesOfLine(lineId: String): List<Route> = routes.filter { it.lineId == lineId }

    /** Index the service pattern, including terminal-only platforms, once per network. */
    val busPatterns: Map<Int, List<Route>> by lazy {
        buildMap<Int, MutableList<Route>> {
            for (route in routes) {
                if (lineById[route.lineId]?.mode != TransitMode.BRT) continue
                for (id in route.stopIds) getOrPut(id) { mutableListOf() }.add(route)
            }
        }
    }

    /** Build the two corridor aliases once; old line refs remain searchable. */
    private val busAliases by lazy {
        buildMap<Int, MutableSet<String>> {
            for (route in routes) {
                val line = lineById[route.lineId] ?: continue
                if (line.mode != TransitMode.BRT) continue
                val number = line.ref.removePrefix("BRT")
                val names = listOf(line.ref, number, line.nameFa, line.nameEn, "BRT" + line.id.removePrefix("brt-"))
                for (id in route.stationIds) getOrPut(id) { linkedSetOf() }.addAll(names)
            }
        }
    }

    internal fun namesOf(station: Station): List<String> =
        listOf(station.nameFa, station.nameEn) + searchAliases[station.id].orEmpty() + busAliases[station.id].orEmpty()

    /** Match all aliases before grouping so a name on either platform finds the stop. */
    fun stopSearch(query: String, language: AppLanguage = AppLanguage.Default): List<Station> =
        search(query, language).distinctBy { BrtPlatforms.logical(it.id) }
            .map { stationById[BrtPlatforms.logical(it.id)] ?: it }

    /** Physical results for direction-specific tools and the guide's membership checks. */
    fun search(query: String, language: AppLanguage = AppLanguage.Default): List<Station> {
        val q = normalize(query)
        fun shown(station: Station) = DisplayNames.station(station, language)
        if (q.isEmpty()) return stations.sortedBy { shown(it) }
        return stations
            .filter { station -> namesOf(station).any { normalize(it).contains(q) } }
            .sortedBy {
                val primary = normalize(shown(it)).indexOf(q)
                if (primary >= 0) primary
                else namesOf(it).minOf { name ->
                    normalize(name).indexOf(q).let { i -> if (i < 0) 99 else i }
                }
            }
    }

    /**
     * Fewest stops, then fewest line changes (a change costs [transferCost] stops).
     * Returns null when the stations are not connected.
     */
    fun plan(
        from: Int,
        to: Int,
        transferCost: Int = 3,
        destinationKind: PlaceKind = BrtPlatforms.inferredKind(to),
    ): List<PlannedStop>? {
        if (from !in stationById || to !in stationById) return null
        val goals = BrtPlatforms.access(to, destinationKind).filter { it in stationById }.toSet().ifEmpty { setOf(to) }
        if (from in goals) return listOf(PlannedStop(from, null, false))

        data class State(val station: Int, val line: String?)
        data class Item(val cost: Int, val state: State)

        val best = HashMap<State, Int>()
        val prev = HashMap<State, State>()
        val queue = PriorityQueue<Item>(INITIAL_QUEUE, compareBy { it.cost })
        val start = State(from, null)
        best[start] = 0
        queue += Item(0, start)
        var goal: State? = null
        while (queue.isNotEmpty()) {
            val (cost, state) = queue.poll()!!
            if (cost > (best[state] ?: Int.MAX_VALUE)) continue
            if (state.station in goals) {
                goal = state; break
            }
            for ((next, line) in edges[state.station].orEmpty()) {
                val change = if (state.line != null && state.line != line) transferCost else 0
                val nextState = State(next, line)
                val nextCost = cost + 1 + change
                if (nextCost < (best[nextState] ?: Int.MAX_VALUE)) {
                    best[nextState] = nextCost
                    prev[nextState] = state
                    queue += Item(nextCost, nextState)
                }
            }
        }
        val states = generateSequence(goal ?: return null) { prev[it] }.toList().reversed()
        return states.mapIndexed { i, s ->
            val nextLine = states.getOrNull(i + 1)?.line
            PlannedStop(
                s.station,
                s.line,
                isTransfer = s.line != null && nextLine != null && nextLine != s.line
            )
        }
    }

    companion object {
        fun normalize(s: String): String = SearchText.normalize(s)
    }
}

/** Starting size of the search queues (PriorityQueue with a comparator and no size exists only from Android 7). */
private const val INITIAL_QUEUE = 64
