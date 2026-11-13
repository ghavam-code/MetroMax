package ir.metroyab.data.reference

import ir.metroyab.engine.CellKnowledge
import ir.metroyab.engine.StationLikelihood
import ir.metroyab.model.Line
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.NeighborKey
import ir.metroyab.model.Rat
import ir.metroyab.model.Route
import ir.metroyab.model.ServingKey
import ir.metroyab.model.Station
import ir.metroyab.model.TrackKey
import ir.metroyab.model.TransitMode
import ir.metroyab.schedule.LineTiming
import ir.metroyab.schedule.PatternStop
import ir.metroyab.schedule.SchedulePattern
import ir.metroyab.schedule.Timetable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
) {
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
    fun build(rows: ReferenceRows): ReferenceData {
        // Only what is open: inactive lines (with their routes) and inactive stations are left out of the app.
        val activeLines = rows.lines.filter { it.active == 1 }.mapTo(HashSet()) { it.id }
        val activeStations = rows.stations.filter { it.active == 1 }.mapTo(HashSet()) { it.id }
        val lines = rows.lines.filter { it.id in activeLines }.map { Line(it.id, it.ref, it.nameFa, it.nameEn, parseColor(it.color), it.network) }
        val stations = rows.stations.filter { it.id in activeStations }
            .map { Station(it.id, it.nameFa, it.nameEn, it.lat, it.lon, it.mapX, it.mapY, it.surface == 1) }
        val openRoutes = rows.routes.filter { it.lineId in activeLines }
        val openRouteIds = openRoutes.mapTo(HashSet()) { it.id }
        val stopsByRoute = rows.routeStops.filter { it.routeId in openRouteIds && it.stationId in activeStations }
            .sortedBy { it.seq }.groupBy { it.routeId }
        val routes = openRoutes.map { r ->
            val stops = stopsByRoute[r.id].orEmpty()
            Route(r.id, r.lineId, r.nameFa, r.nameEn, stops.map { it.stationId },
                passStationIds = stops.filter { it.service == 0 }.mapTo(HashSet()) { it.stationId },
                surfaceStationIds = stops.filter { it.surface == 1 }.mapTo(HashSet()) { it.stationId })
        }
        val serving = rows.cellStations.mapNotNull { e ->
            val rat = parseRat(e.rat) ?: return@mapNotNull null
            ServingKey(e.mcc, e.mnc, rat, e.cid) to StationLikelihood(e.stationId, e.p, e.lineId, e.routeId)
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
        // ... and the unopened end of an open line (its stations are inactive): the whole route, drawn closed where a station is.
        val closedRoutes = rows.routes.filter { r -> r.lineId !in activeLines || rows.routeStops.any { it.routeId == r.id && it.stationId !in activeStations } }
        val closedStops = rows.routeStops.filter { s -> closedRoutes.any { it.id == s.routeId } }.sortedBy { it.seq }.groupBy { it.routeId }
        val closedIds = closedStops.values.flatten().mapTo(HashSet()) { it.stationId }
        val closed = if (closedRoutes.isEmpty()) null else MetroNetwork(
            closedLines.map { Line(it.id, it.ref, it.nameFa, it.nameEn, parseColor(it.color), it.network) },
            rows.stations.filter { it.id in closedIds }.map { Station(it.id, it.nameFa, it.nameEn, it.lat, it.lon, it.mapX, it.mapY, it.surface == 1) },
            closedRoutes.map { r -> Route(r.id, r.lineId, r.nameFa, r.nameEn, closedStops[r.id].orEmpty().map { it.stationId }) },
        )
        val metro = network.subnetwork(TransitMode.METRO)
        val brt = network.subnetwork(TransitMode.BRT).takeIf { it.lines.isNotEmpty() }
        val brtIds = brt?.stations?.mapTo(HashSet()) { it.id }.orEmpty()
        fun <K> split(m: Map<K, List<StationLikelihood>>, inBrt: Boolean) =
            m.mapValues { (_, l) -> l.filter { (it.stationId in brtIds) == inBrt } }.filterValues { it.isNotEmpty() }
        return ReferenceData(
            network = network,
            knowledge = if (brtIds.isEmpty()) CellKnowledge(serving, neighbor) else CellKnowledge(split(serving, false), split(neighbor, false)),
            meta = rows.meta.associate { it.key to it.value },
            timetable = timetable(rows, network),
            metro = metro,
            brt = brt,
            brtKnowledge = CellKnowledge(split(serving, true), split(neighbor, true)),
            lineTimes = rows.lineTimes.associate {
                it.lineId to LineTiming(it.lineId, it.hopS, it.headwayDayS, it.headwayNightS, it.firstS, it.lastS)
            },
            closed = closed,
        )
    }

    private fun timetable(rows: ReferenceRows, network: MetroNetwork): Timetable {
        val stops = rows.ttPatternStops.groupBy { it.patternId }
        val trips = rows.ttTrips.groupBy { it.patternId }
        val lineOfRoute = network.routes.associate { it.id to it.lineId }
        return Timetable(rows.ttPatterns.mapNotNull { p ->
            val line = lineOfRoute[p.routeId] ?: return@mapNotNull null
            val ps = stops[p.id].orEmpty().sortedBy { it.seq }.map { PatternStop(it.stationId, it.offsetS) }
            val ts = trips[p.id].orEmpty().sortedBy { it.startS }
            if (ps.size < 2 || ts.isEmpty()) return@mapNotNull null
            SchedulePattern(p.id, p.routeId, line, p.dayType, ps,
                ts.map { it.tripNo }.toIntArray(), ts.map { it.startS }.toIntArray())
        })
    }

    private fun parseRat(value: String): Rat? = Rat.entries.firstOrNull { it.name == value }

    private fun parseColor(hex: String): Long =
        hex.removePrefix("#").toLongOrNull(16)?.let { 0xFF000000 or it } ?: 0xFF888888
}

/** Loads the reference DB once into memory (a few hundred KB at most). */
class ReferenceRepository(private val dbProvider: () -> ReferenceDatabase) {
    private val mutex = Mutex()
    private var cached: ReferenceData? = null

    suspend fun get(): ReferenceData = mutex.withLock {
        cached ?: withContext(Dispatchers.IO) { load(dbProvider().dao()) }.also { cached = it }
    }

    private suspend fun load(dao: ReferenceDao): ReferenceData = ReferenceBuilder.build(
        ReferenceRows(
            dao.lines(), dao.stations(), dao.routes(), dao.routeStops(), dao.cellStations(),
            dao.neighborStations(), dao.meta(), dao.trackBends(),
            dao.ttPatterns(), dao.ttPatternStops(), dao.ttTrips(), dao.lineTimes(), dao.geoTracks(),
        ),
    )
}
