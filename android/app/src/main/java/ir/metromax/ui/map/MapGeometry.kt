package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import ir.metromax.engine.Estimate
import ir.metromax.model.MapPlane
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TrackKey
import ir.metromax.model.TransitMode
import ir.metromax.ui.map.MapGeometry.Companion.SNAP_M

/** A drawable track piece between two neighbouring stations of one line, with bends in between. */
/** A point on a track and the unit direction of travel there (zero when unknown). */
data class TrackPoint(val position: Offset, val direction: Offset)

/** A request to centre the map on [stationId]; [request] tells two requests for the same station apart. */
data class StationFocus(val stationId: Int, val request: Long)

data class MapSegment(
    val lineId: String,
    val color: Long,
    val from: Int,
    val to: Int,
    val via: List<Offset> = emptyList(),
    /** A BRT corridor (drawn thinner and dashed, under the metro). */
    val brt: Boolean = false,
    /** A line not open yet (drawn grey and dashed). */
    val closed: Boolean = false,
)

/**
 * Station positions in a flat "world", y down. Uses the schematic layout from the
 * reference DB (1 hop = [UNIT] world units) and falls back to geographic positions
 * (metres) when the DB has none. Pure geometry; no Compose state.
 */
class MapGeometry(
    network: MetroNetwork, val plane: MapPlane, geographic: Boolean = false,
    closedLines: Set<String> = emptySet(), val closedStations: Set<Int> = emptySet(),
) {
    val points: Map<Int, Offset>
    val isSchematic: Boolean

    /** All stations. */
    val bounds: Rect

    /** The dense central part (long suburban branches excluded) - the default view. */
    val coreBounds: Rect
    val segments: List<MapSegment>
    val interchanges: Set<Int> =
        network.stations.filter { network.linesOf(it.id).size > 1 }.map { it.id }.toSet()

    /** Under construction: trains pass without stopping (drawn as a dark ring). */
    val passOnly: Set<Int> = network.passOnly

    /** BRT stations (drawn as small squares, the bus-stop sign). */
    val brtStations: Set<Int> = network.lines.filter { it.mode == TransitMode.BRT }
        .flatMapTo(HashSet()) { line -> network.routesOfLine(line.id).flatMap { it.stationIds } }

    init {
        val located = network.stations.filter { it.lat != null && it.lon != null }
        val laidOut = network.stations.filter { it.mapX != null && it.mapY != null }
        // Judged on the metro: BRT stops the data cannot place yet (no position) are simply not drawn.
        val metroIds = network.lines.filter { it.mode != TransitMode.BRT }
            .flatMapTo(HashSet()) { line ->
                network.routesOfLine(line.id).flatMap { r -> r.stationIds }
            }
        val metroStations = network.stations.filter { it.id in metroIds || metroIds.isEmpty() }
        isSchematic =
            !geographic && laidOut.isNotEmpty() && metroStations.count { it.mapX != null && it.mapY != null } >= metroStations.size * 0.8
        val placed = if (isSchematic) {
            laidOut.associate {
                it.id to Offset(
                    (it.mapX!! * UNIT).toFloat(),
                    (it.mapY!! * UNIT).toFloat()
                )
            }
        } else {
            betweenNeighbours(network, located.associate { it.id to project(it.lat!!, it.lon!!) })
        }
        bounds = if (placed.isEmpty()) Rect(-1f, -1f, 1f, 1f) else Rect(
            placed.values.minOf { it.x }, placed.values.minOf { it.y },
            placed.values.maxOf { it.x }, placed.values.maxOf { it.y },
        )
        coreBounds = if (placed.size < 10) bounds else {
            val xs = placed.values.map { it.x }.sorted()
            val ys = placed.values.map { it.y }.sorted()
            fun pct(v: List<Float>, q: Float) = v[((v.size - 1) * q).toInt()]
            Rect(pct(xs, CORE_LOW), pct(ys, CORE_LOW), pct(xs, CORE_HIGH), pct(ys, CORE_HIGH))
        }
        // Both directions of a line share the same track: draw each piece once.
        val seen = HashSet<Triple<String, Int, Int>>()
        // BRT first, so the metro is drawn on top where the two cross.
        segments = network.routes.sortedBy { network.lineById[it.lineId]?.mode != TransitMode.BRT }
            .flatMap { route ->
                val color = network.lineById[route.lineId]?.color ?: 0xFF888888
                route.stationIds.zipWithNext().mapNotNull { (a, b) ->
                    val key = Triple(route.lineId, minOf(a, b), maxOf(a, b))
                    if (a in placed && b in placed && seen.add(key)) {
                        val bends = if (isSchematic) network.trackBends[TrackKey(
                            route.lineId,
                            minOf(a, b),
                            maxOf(a, b)
                        )] else null
                        val via = if (isSchematic) bends.orEmpty()
                            .map { (x, y) -> Offset((x * UNIT).toFloat(), (y * UNIT).toFloat()) }
                        // The real course of the rails (where OSM has it); else the hop is drawn straight.
                        else network.geoBends[TrackKey(
                            route.lineId,
                            minOf(a, b),
                            maxOf(a, b)
                        )].orEmpty().map { (la, lo) -> project(la, lo) }
                        MapSegment(
                            route.lineId,
                            color,
                            minOf(a, b),
                            maxOf(a, b),
                            via,
                            brt = network.lineById[route.lineId]?.mode == TransitMode.BRT,
                            closed = route.lineId in closedLines || a in closedStations || b in closedStations
                        )
                    } else null
                }
            }
        points = onTrack(placed, closedStations, network)
    }

    /** Built once per network, shared by drawing, train projection and collision checks. */
    internal class Track(val segment: MapSegment, val points: List<Offset>) {
        val bounds = Rect(
            points.minOf { it.x }, points.minOf { it.y },
            points.maxOf { it.x }, points.maxOf { it.y })
    }

    internal val tracks = segments.map { s ->
        Track(s, buildList(s.via.size + 2) {
            add(points.getValue(s.from))
            addAll(s.via)
            add(points.getValue(s.to))
        })
    }

    /** Fits the initial view to the open tracks rather than distant, unopened stations. */
    fun openTrackBounds(): Rect? = initialBounds

    private val initialBounds by lazy { computeOpenBounds() }

    /** Reuse the track bounds; a camera reset should not flatten thousands of bend points. */
    private fun computeOpenBounds(): Rect? {
        val track = tracks.filterNot { it.segment.closed }
        if (track.isEmpty()) return null
        val stations = segments.asSequence().filterNot { it.closed }
            .flatMap { sequenceOf(it.from, it.to) }.distinct().mapNotNull { points[it]?.x }.sorted()
            .toList()
        val middle = (stations[(stations.size - 1) / 2] + stations[stations.size / 2]) / 2
        val halfWidth = maxOf(middle - track.minOf { it.bounds.left }, track.maxOf { it.bounds.right } - middle)
        return Rect(
            middle - halfWidth,
            track.minOf { it.bounds.top },
            middle + halfWidth,
            track.maxOf { it.bounds.bottom })
    }

    /**
     * City map: an unopened station (its "no entry" dot) on an open line sits on the nearest point of that line's drawn
     * rails when it is within [SNAP_M] of them. Its known position is only approximate (Vavan: from the official map),
     * and a dot beside the line reads as another place. Only the station's own lines: an unopened line's stations
     * (Karaj line 2 north of Golshahr) were pulled onto the Hashtgerd line a kilometre away. Only the drawing moves;
     * the station's data keeps its position.
     */
    private fun onTrack(
        placed: Map<Int, Offset>,
        ids: Set<Int>,
        network: MetroNetwork
    ): Map<Int, Offset> {
        if (isSchematic || ids.isEmpty()) return placed
        val out = HashMap(placed)
        // Map units per metre: the geographic plane is in metres (MapPlane).
        val scale = 1f
        for (id in ids) {
            val p = placed[id] ?: continue
            val own = network.linesOf(id).mapTo(HashSet()) { it.id }
            var best: Offset? = null
            var bestD = Float.MAX_VALUE
            for (s in segments) {
                if (s.closed || s.brt || s.lineId !in own) continue
                val path =
                    listOf(placed[s.from] ?: continue) + s.via + listOf(placed[s.to] ?: continue)
                for ((u, v) in path.zipWithNext()) {
                    val d = v - u
                    val len2 = d.x * d.x + d.y * d.y
                    val t =
                        if (len2 == 0f) 0f else (((p - u).x * d.x + (p - u).y * d.y) / len2).coerceIn(
                            0f,
                            1f
                        )
                    val q = u + d * t
                    val dist = (p - q).getDistance()
                    if (dist < bestD) {
                        bestD = dist; best = q
                    }
                }
            }
            if (best != null && bestD <= SNAP_M * scale) out[id] = best
        }
        return out
    }

    /**
     * City map: a stop no source has a position for (a few BRT stops) is drawn evenly spaced between its
     * located neighbours on the line, so the line is not cut there. Only the drawing: the station itself
     * still has no position (the GPS never snaps to it).
     */
    private fun betweenNeighbours(
        network: MetroNetwork,
        known: Map<Int, Offset>
    ): Map<Int, Offset> {
        val out = HashMap(known)
        for (route in network.routes) {
            val ids = route.stationIds
            var i = 0
            while (i < ids.size) {
                if (ids[i] in out) {
                    i++; continue
                }
                val from = i - 1
                var to = i
                while (to < ids.size && ids[to] !in out) to++
                val a = ids.getOrNull(from)?.let(out::get)
                val b = ids.getOrNull(to)?.let(out::get)
                if (a != null && b != null) {
                    val gaps = to - from
                    for (k in i until to) out[ids[k]] = a + (b - a) * ((k - from).toFloat() / gaps)
                }
                i = to
            }
        }
        return out
    }

    private val segmentByKey by lazy {
        tracks.associateBy { it.segment.run { Triple(lineId, from, to) } }
    }
    private val routesByLine: Map<String, List<List<Int>>> =
        network.routes.groupBy({ it.lineId }, { it.stationIds })

    /**
     * Point [fraction] of the way from station [a] to station [b] along line [lineId]'s
     * drawn track (bends and stations passed without stopping included).
     */
    fun pointBetween(lineId: String, a: Int, b: Int, fraction: Double): TrackPoint? {
        val path = trackPath(lineId, a, b) ?: return null
        if (path.size < 2) return path.firstOrNull()?.let { TrackPoint(it, Offset.Zero) }
        val lengths = path.zipWithNext { p, q -> (q - p).getDistance() }
        var remaining = lengths.sum() * fraction.coerceIn(0.0, 1.0).toFloat()
        for ((i, len) in lengths.withIndex()) {
            if (remaining <= len || i == lengths.lastIndex) {
                val t = if (len > 0f) (remaining / len).coerceIn(0f, 1f) else 0f
                val step = path[i + 1] - path[i]
                return TrackPoint(path[i] + step * t, if (len > 0f) step / len else Offset.Zero)
            }
            remaining -= len
        }
        return TrackPoint(path.last(), Offset.Zero)
    }

    /** Polyline from [a] to [b] following one route of the line through the stations between. */
    private fun trackPath(lineId: String, a: Int, b: Int): List<Offset>? {
        val stations = routesByLine[lineId].orEmpty().firstNotNullOfOrNull { ids ->
            val i = ids.indexOf(a)
            val j = ids.indexOf(b)
            if (i >= 0 && j > i) ids.subList(i, j + 1) else null
        } ?: return null
        val out = mutableListOf<Offset>()
        for ((x, y) in stations.zipWithNext()) {
            val seg = segmentByKey[Triple(lineId, minOf(x, y), maxOf(x, y))]
            val piece = seg?.let { if (it.segment.from == x) it.points else it.points.asReversed() }
                ?: listOfNotNull(points[x], points[y])
            if (out.isNotEmpty()) out.removeAt(out.lastIndex)
            out += piece
        }
        return out
    }

    /**
     * Where to draw "you are here". At the station until the radio says the train left
     * ([Estimate.departedAtMillis]), then along the track towards the next station by the
     * time since departure ([runMillis]: the scheduled run when the train is known). Only
     * while [riding]: someone waiting on a platform or walking to a transfer stays put.
     *
     * The accelerometer is never used: it cannot tell a standing train from a moving one,
     * and its flips made the marker jump back and forth (Chehel Tan -> Ahang, Nov 2026).
     * Time since departure only grows, so the marker never moves backwards - except when the
     * train should long have reached the next station while the cells still firmly say this
     * one: then the user is on the platform after all (got off early, Ahang).
     */
    fun markerPosition(
        estimate: Estimate,
        now: Long,
        riding: Boolean,
        runMillis: Long = DEFAULT_HOP_MS
    ): TrackPoint? {
        val cur = estimate.stationId ?: return null
        val here = points[cur] ?: return null
        val atStation = TrackPoint(here, Offset.Zero)
        val next = estimate.nextStationId ?: return atStation
        val left = estimate.departedAtMillis
        if (!riding || left <= 0L || next !in points) return atStation
        val since = now - left
        // The scheduled run includes a stop; the part after departure is the run itself.
        val run = (runMillis - DWELL_MS).coerceAtLeast(MIN_RUN_MS)
        if (since > run * OVERDUE_FACTOR && estimate.probability >= AT_STATION_PROBABILITY) return atStation
        val t = (since.toDouble() / run).coerceIn(0.0, MAX_PROGRESS)
        if (t <= 0.0) return atStation
        val line =
            estimate.lineId?.takeIf { trackPath(it, cur, next) != null } ?: lineBetween(cur, next)
        line?.let { pointBetween(it, cur, next, t) }?.let { return it }
        val to = points.getValue(next) - here
        return TrackPoint(here + to * t.toFloat(), to / to.getDistance().coerceAtLeast(1f))
    }

    /** A line on which [a] and [b] are on one route (either direction). */
    private fun lineBetween(a: Int, b: Int): String? =
        routesByLine.entries.firstOrNull { (_, routes) ->
            routes.any { ids -> ids.indexOf(a).let { i -> i >= 0 && ids.indexOf(b) > i } }
        }?.key

    /** Puts a geographic point in the same world as this map's tracks and streets. */
    fun project(lat: Double, lon: Double): Offset = plane.project(lat, lon)

    /** Converts a point picked on this map back to latitude and longitude. */
    fun unproject(p: Offset): Pair<Double, Double> =
        plane.lat(p.y.toDouble()) to plane.lon(p.x.toDouble())

    companion object {
        /**
         * Only what the map shows of [estimate] (see [markerPosition]): two scans that look
         * the same on the map give equal values, so the map - and its full redraw - is
         * skipped instead of repeated every few seconds.
         */
        fun mapView(estimate: Estimate): Estimate = Estimate.Empty.copy(
            stationId = estimate.stationId,
            nextStationId = estimate.nextStationId,
            departedAtMillis = estimate.departedAtMillis,
            arrivedAtMillis = estimate.arrivedAtMillis,
            lineId = estimate.lineId,
            probability = if (estimate.probability >= AT_STATION_PROBABILITY) 1.0 else 0.0,
        )

        /** One schematic hop in world units - about one real hop in metres, so both modes zoom alike. */
        const val UNIT = 1_000.0
        const val DEFAULT_HOP_MS = 140_000L   // measured on the first rides

        /** How far an unopened station's dot may be moved onto the rails (see onTrack). */
        private const val SNAP_M = 2_000f
        private const val CORE_LOW = 0.08f
        private const val CORE_HIGH = 0.92f

        /** Never draw the marker *at* the next station before the engine confirms arrival. */
        private const val MAX_PROGRESS = 0.85

        /** Typical stop, included in the timetable's station-to-station times. */
        private const val DWELL_MS = 30_000L
        private const val MIN_RUN_MS = 30_000L

        /** No arrival after this many run times: the train left without us. */
        private const val OVERDUE_FACTOR = 2.5
        private const val AT_STATION_PROBABILITY = 0.8
    }
}

/** Adapts metre coordinates to the map UI for both the network and its borders. */
internal fun MapPlane.project(lat: Double, lon: Double): Offset =
    Offset(x(lon).toFloat(), y(lat).toFloat())
