package ir.metromax.data.reference

import ir.metromax.engine.CellKnowledge
import ir.metromax.engine.StationLikelihood
import ir.metromax.model.City
import ir.metromax.model.Line
import ir.metromax.model.MapPlane
import ir.metromax.model.MetroNetwork
import ir.metromax.model.NeighborKey
import ir.metromax.model.Rat
import ir.metromax.model.Route
import ir.metromax.model.ServingKey
import ir.metromax.model.Station
import ir.metromax.model.TrackKey
import ir.metromax.model.TransitMode
import ir.metromax.schedule.LineTiming
import ir.metromax.schedule.PatternStop
import ir.metromax.schedule.SchedulePattern
import ir.metromax.schedule.Timetable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.Boolean
import kotlin.Long
import kotlin.String
import kotlin.also
import kotlin.apply
import kotlin.collections.HashSet
import kotlin.collections.List
import kotlin.collections.Map
import kotlin.collections.addAll
import kotlin.collections.associate
import kotlin.collections.component1
import kotlin.collections.component2
import kotlin.collections.contains
import kotlin.collections.emptyList
import kotlin.collections.emptyMap
import kotlin.collections.filter
import kotlin.collections.filterValues
import kotlin.collections.first
import kotlin.collections.firstOrNull
import kotlin.collections.flatMapTo
import kotlin.collections.flatten
import kotlin.collections.forEach
import kotlin.collections.groupBy
import kotlin.collections.isEmpty
import kotlin.collections.isNotEmpty
import kotlin.collections.map
import kotlin.collections.mapNotNull
import kotlin.collections.mapTo
import kotlin.collections.mapValues
import kotlin.collections.orEmpty
import kotlin.collections.plusAssign
import kotlin.collections.sortedBy
import kotlin.collections.toIntArray
import kotlin.compareTo
import kotlin.let
import kotlin.map
import kotlin.ranges.contains
import kotlin.ranges.first
import kotlin.sequences.associate
import kotlin.sequences.filter
import kotlin.sequences.first
import kotlin.sequences.flatMapTo
import kotlin.sequences.flatten
import kotlin.sequences.groupBy
import kotlin.sequences.map
import kotlin.sequences.mapNotNull
import kotlin.sequences.mapTo
import kotlin.sequences.sortedBy
import kotlin.takeIf
import kotlin.text.associate
import kotlin.text.contains
import kotlin.text.filter
import kotlin.text.first
import kotlin.text.flatMapTo
import kotlin.text.get
import kotlin.text.groupBy
import kotlin.text.isEmpty
import kotlin.text.lines
import kotlin.text.map
import kotlin.text.mapNotNull
import kotlin.text.mapTo
import kotlin.text.removePrefix
import kotlin.text.toLongOrNull
import kotlin.to

/**
 * Everything static the app knows: the network and the verified cell mappings.
 * [network] is all of it (metro and BRT) for the screens; detection runs per mode on
 * [metro] / [brt] with [knowledge] / [brtKnowledge], so the BRT never changes the metro's.
 */
data class ReferenceData(
    val network: MetroNetwork,
    val knowledge: CellKnowledge,
    val meta: Map<String, String>,
    val timetable: Timetable = Timetable.Empty,
    val metro: MetroNetwork = network,
    /** Null when the data has no BRT line. */
    val brt: MetroNetwork? = null,
    val brtKnowledge: CellKnowledge = CellKnowledge.Empty,
    /** BRT lines' average hop time and headway (no timetable exists for buses). */
    val lineTimes: Map<String, LineTiming> = emptyMap(),
    /** Lines not open yet, with their stations: only the map draws them (greyed, marked closed); nothing else sees them. */
    val closed: MetroNetwork? = null,
    /** The city this data was cut to (Settings). */
    val city: City = City.Default,
) {
    /** Coordinates for the routes and map assets of this reference snapshot. */
    val mapPlane = MapPlane(city)
    val dataVersion: String? get() = meta["data_version"]
}

/** The raw rows of the reference DB (from Room in the app, from JDBC in replay tests). */
class ReferenceRows(
    val lines: List<LineEntity>,
    val stations: List<StationEntity>,
    val routes: List<RouteEntity>,
    val routeStops: List<RouteStopEntity>,
    val cellStations: List<CellStationEntity>,
    val neighborStations: List<NeighborStationEntity>,
    val meta: List<MetaEntity>,
    val trackBends: List<TrackBendEntity>,
    val ttPatterns: List<TtPatternEntity> = emptyList(),
    val ttPatternStops: List<TtPatternStopEntity> = emptyList(),
    val ttTrips: List<TtTripEntity> = emptyList(),
    val lineTimes: List<LineTimeEntity> = emptyList(),
    val geoTracks: List<GeoTrackEntity> = emptyList(),
)

/** Turns [ReferenceRows] into the in-memory model. Pure - shared by the app and the tests. */
object ReferenceBuilder {
    fun build(all: ReferenceRows, city: City = City.Default): ReferenceData {
        val rows = forCity(all, city)
        // Only what is open: inactive lines (with their routes) and inactive stations are left out of the app.
        val activeLines = rows.lines.filter { it.active == 1 }.mapTo(HashSet()) { it.id }
        val activeStations = rows.stations.filter { it.active == 1 }.mapTo(HashSet()) { it.id }
        val lines = rows.lines.filter { it.id in activeLines }.map(::lineModel)
        val stations = rows.stations.filter { it.id in activeStations }
            .map(::stationModel)
        val openRoutes = rows.routes.filter { it.lineId in activeLines }
        val openRouteIds = openRoutes.mapTo(HashSet()) { it.id }
        val stopsByRoute =
            rows.routeStops.filter { it.routeId in openRouteIds && it.stationId in activeStations }
                .sortedBy { it.seq }.groupBy { it.routeId }
        val routes = openRoutes.map { r ->
            val stops = stopsByRoute[r.id].orEmpty()
            Route(
                r.id, r.lineId, r.nameFa, r.nameEn, stops.map { it.stationId },
                passStationIds = stops.filter { it.service == 0 }.mapTo(HashSet()) { it.stationId },
                surfaceStationIds = stops.filter { it.surface == 1 }
                    .mapTo(HashSet()) { it.stationId })
        }
        val serving = rows.cellStations.mapNotNull { e ->
            val rat = parseRat(e.rat) ?: return@mapNotNull null
            ServingKey(e.mcc, e.mnc, rat, e.cid) to StationLikelihood(
                e.stationId,
                e.p,
                e.lineId,
                e.routeId
            )
        }.groupBy({ it.first }, { it.second })
        val neighbor = rows.neighborStations.mapNotNull { e ->
            val rat = parseRat(e.rat) ?: return@mapNotNull null
            NeighborKey(e.mcc, e.mnc, rat, e.arfcn, e.pci) to StationLikelihood(e.stationId, e.p)
        }.groupBy({ it.first }, { it.second })
        val bends = rows.trackBends.sortedBy { it.seq }.groupBy(
            { TrackKey(it.lineId, it.stationA, it.stationB) }, { it.x to it.y },
        )
        val geoBends = rows.geoTracks.sortedBy { it.seq }.groupBy(
            { TrackKey(it.lineId, it.stationA, it.stationB) }, { it.lat to it.lon },
        )
        val network = MetroNetwork(lines, stations, routes, bends, geoBends)
        // The closed part, for the map alone.
        val closedLines = rows.lines.filter { it.id !in activeLines }
        // An unopened station of an open line (Vavan) is only its "no entry" dot: the open line itself is already drawn
        // along its real course. (Adding its whole route again drew a second, straight dashed line over the real one.)
        val closedRoutes = rows.routes.filter { r -> r.lineId !in activeLines }
        val closedRouteIds = closedRoutes.mapTo(HashSet()) { it.id }
        val closedStops =
            rows.routeStops.filter { it.routeId in closedRouteIds }.sortedBy { it.seq }
                .groupBy { it.routeId }
        val unopened =
            rows.routeStops.filter { it.routeId in openRouteIds && it.stationId !in activeStations }
                .mapTo(HashSet()) { it.stationId }
        val closedIds = closedStops.values.flatten().mapTo(HashSet()) { it.stationId }
            .apply { addAll(unopened) }
        val closed = if (closedIds.isEmpty()) null else MetroNetwork(
            closedLines.map(::lineModel),
            rows.stations.filter { it.id in closedIds }.map(::stationModel),
            closedRoutes.map { r ->
                Route(
                    r.id,
                    r.lineId,
                    r.nameFa,
                    r.nameEn,
                    closedStops[r.id].orEmpty().map { it.stationId })
            },
        )
        val metro = network.subnetwork(TransitMode.METRO)
        val brt = network.subnetwork(TransitMode.BRT).takeIf { it.lines.isNotEmpty() }
        val brtIds = brt?.stations?.mapTo(HashSet()) { it.id }.orEmpty()
        fun <K> split(m: Map<K, List<StationLikelihood>>, inBrt: Boolean) =
            m.mapValues { (_, l) -> l.filter { (it.stationId in brtIds) == inBrt } }
                .filterValues { it.isNotEmpty() }
        return ReferenceData(
            network = network,
            knowledge = if (brtIds.isEmpty()) CellKnowledge(serving, neighbor) else CellKnowledge(
                split(serving, false),
                split(neighbor, false)
            ),
            meta = rows.meta.associate { it.key to it.value },
            timetable = timetable(rows, network),
            metro = metro,
            brt = brt,
            brtKnowledge = CellKnowledge(split(serving, true), split(neighbor, true)),
            lineTimes = rows.lineTimes.associate {
                it.lineId to LineTiming(
                    it.lineId,
                    it.hopS,
                    it.headwayDayS,
                    it.headwayNightS,
                    it.firstS,
                    it.lastS
                )
            },
            closed = closed,
            city = city,
        )
    }

    /** Every city's open metro lines with their routes and stations; nothing to track with (see [MetroCatalog]). */
    fun catalog(rows: ReferenceRows, includeBus: Boolean = false): MetroCatalog {
        val lines = rows.lines.filter { it.active == 1 && (includeBus || it.network != Line.BRT_NETWORK) }
            .map(::lineModel)
        val lineIds = lines.mapTo(HashSet()) { it.id }
        val open = rows.stations.filter { it.active == 1 }.mapTo(HashSet()) { it.id }
        val stops = rows.routeStops.filter { it.stationId in open }.sortedBy { it.seq }
            .groupBy { it.routeId }
        val routes = rows.routes.filter { it.lineId in lineIds }.map { r ->
            val of = stops[r.id].orEmpty()
            Route(
                r.id, r.lineId, r.nameFa, r.nameEn, of.map { it.stationId },
                passStationIds = of.filter { it.service == 0 }.mapTo(HashSet()) { it.stationId })
        }
        val used = routes.flatMapTo(HashSet()) { it.stationIds }
        val stations = rows.stations.filter { it.id in used }
            .map(::stationModel)
        return MetroCatalog(MetroNetwork(lines, stations, routes))
    }

    /** Only [city]'s lines, with their routes, stations, cells, courses and timetable. */
    fun forCity(rows: ReferenceRows, city: City): ReferenceRows {
        val lines = rows.lines.filter { city.owns(it.network) }
        if (lines.size == rows.lines.size) return rows
        val lineIds = lines.mapTo(HashSet()) { it.id }
        val routes = rows.routes.filter { it.lineId in lineIds }
        val routeIds = routes.mapTo(HashSet()) { it.id }
        val stops = rows.routeStops.filter { it.routeId in routeIds }
        val stationIds = stops.mapTo(HashSet()) { it.stationId }
        // A station on no route at all (old data) belongs to Tehran's.
        val onSomeRoute = rows.routeStops.mapTo(HashSet()) { it.stationId }
        if (city == City.TEHRAN) rows.stations.forEach { if (it.id !in onSomeRoute) stationIds += it.id }
        val patterns = rows.ttPatterns.filter { it.routeId in routeIds }
        val patternIds = patterns.mapTo(HashSet()) { it.id }
        return ReferenceRows(
            lines,
            rows.stations.filter { it.id in stationIds },
            routes,
            stops,
            rows.cellStations.filter { it.stationId in stationIds },
            rows.neighborStations.filter { it.stationId in stationIds },
            rows.meta,
            rows.trackBends.filter { it.lineId in lineIds },
            patterns,
            rows.ttPatternStops.filter { it.patternId in patternIds },
            rows.ttTrips.filter { it.patternId in patternIds },
            rows.lineTimes.filter { it.lineId in lineIds },
            rows.geoTracks.filter { it.lineId in lineIds },
        )
    }

    internal fun timetable(rows: ReferenceRows, network: MetroNetwork): Timetable {
        val stops = rows.ttPatternStops.groupBy { it.patternId }
        val trips = rows.ttTrips.groupBy { it.patternId }
        val lineOfRoute = network.routes.associate { it.id to it.lineId }
        return Timetable(rows.ttPatterns.mapNotNull { p ->
            val line = lineOfRoute[p.routeId] ?: return@mapNotNull null
            val ps = stops[p.id].orEmpty().sortedBy { it.seq }
                .map { PatternStop(it.stationId, it.offsetS) }
            val ts = trips[p.id].orEmpty().sortedBy { it.startS }
            if (ps.size < 2 || ts.isEmpty()) return@mapNotNull null
            SchedulePattern(
                p.id,
                p.routeId,
                line,
                p.dayType,
                ps,
                ts.map { it.tripNo }.toIntArray(),
                ts.map { it.startS }.toIntArray(),
                express = p.express == 1
            )
        })
    }

    private fun parseRat(value: String): Rat? = Rat.entries.firstOrNull { it.name == value }

    /** Maps the persisted line consistently for route planning, the catalog and the map. */
    private fun lineModel(row: LineEntity): Line =
        Line(row.id, row.ref, row.nameFa, row.nameEn, parseColor(row.color), row.network)

    /** Keeps station coordinates and surface flags consistent across reference views. */
    private fun stationModel(row: StationEntity): Station =
        Station(
            row.id,
            row.nameFa,
            row.nameEn,
            row.lat,
            row.lon,
            row.mapX,
            row.mapY,
            row.surface == 1
        )

    private fun parseColor(hex: String): Long =
        hex.removePrefix("#").toLongOrNull(16)?.let { 0xFF000000 or it } ?: 0xFF888888
}

/**
 * Loads the reference DB once into memory (a few hundred KB at most) and cuts it to the city chosen in
 * Settings ([city]); the last city's cut is kept, so switching back and forth costs one build.
 */
class ReferenceRepository(
    private val dbProvider: () -> ReferenceDatabase,
    private val city: suspend () -> City = { City.Default },
    private val searchAliases: suspend () -> Map<Int, List<String>> = { emptyMap() },
) {
    private val mutex = Mutex()
    private var rows: ReferenceRows? = null
    private var cached: ReferenceData? = null

    private var everyCity: MetroCatalog? = null

    /** All cities, built once. */
    suspend fun catalog(): MetroCatalog = mutex.withLock {
        everyCity ?: withContext(Dispatchers.IO) {
            val all = rows ?: load(dbProvider().dao()).also { rows = it }
            val aliases = searchAliases()
            val built = ReferenceBuilder.catalog(all)
            MetroCatalog(built.network.withSearchAliases(aliases))
        }.also { everyCity = it }
    }

    /** Limit the directory to the selected city while keeping its bus platforms. */
    internal suspend fun roomDirectory(selected: City) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val all = rows ?: load(dbProvider().dao()).also { rows = it }
            val catalog = MetroCatalog(ReferenceBuilder.catalog(all, includeBus = true).cityNetwork(selected))
            ir.metromax.chat.RoomDirectory(catalog, ReferenceBuilder.timetable(all, catalog.network), selected)
        }
    }

    suspend fun get(): ReferenceData {
        val want = city()
        return mutex.withLock {
            cached?.takeIf { it.city == want } ?: withContext(Dispatchers.IO) {
                val all = rows ?: load(dbProvider().dao()).also { rows = it }
                val built = ReferenceBuilder.build(all, want)
                val aliases = searchAliases()
                built.copy(
                    network = built.network.withSearchAliases(aliases),
                    metro = built.metro.withSearchAliases(aliases),
                    brt = built.brt?.withSearchAliases(aliases),
                    closed = built.closed?.withSearchAliases(aliases),
                )
            }.also { cached = it }
        }
    }

    private suspend fun load(dao: ReferenceDao): ReferenceRows = ReferenceRows(
        dao.lines(), dao.stations(), dao.routes(), dao.routeStops(), dao.cellStations(),
        dao.neighborStations(), dao.meta(), dao.trackBends(),
        dao.ttPatterns(), dao.ttPatternStops(), dao.ttTrips(), dao.lineTimes(), dao.geoTracks(),
    ).also { loaded ->
        val version = loaded.meta.firstOrNull { it.key == "data_version" }?.value?.toLongOrNull()
        android.util.Log.i("ReferenceRead", "version=$version cells=${ReferenceGeneration.fingerprint(loaded.cellStations)}")
    }
}
