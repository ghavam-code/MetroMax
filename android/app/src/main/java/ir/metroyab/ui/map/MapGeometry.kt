package ir.metroyab.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import ir.metroyab.engine.Estimate
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.MotionState
import ir.metroyab.model.TrackKey
import kotlin.math.cos

/** A drawable track piece between two neighbouring stations of one line, with bends in between. */
data class MapSegment(val lineId: String, val color: Long, val from: Int, val to: Int, val via: List<Offset> = emptyList())

/**
 * Station positions in a flat "world", y down. Uses the schematic layout from the
 * reference DB (1 hop = [UNIT] world units) and falls back to geographic positions
 * (metres) when the DB has none. Pure geometry; no Compose state.
 */
class MapGeometry(network: MetroNetwork) {
    val points: Map<Int, Offset>
    val isSchematic: Boolean
    /** All stations. */
    val bounds: Rect
    /** The dense central part (long suburban branches excluded) - the default view. */
    val coreBounds: Rect
    val segments: List<MapSegment>
    val interchanges: Set<Int> = network.stations.filter { network.linesOf(it.id).size > 1 }.map { it.id }.toSet()
    /** Under construction: trains pass without stopping (drawn as a dark ring). */
    val passOnly: Set<Int> = network.passOnly

    init {
        val located = network.stations.filter { it.lat != null && it.lon != null }
        val lat0 = located.map { it.lat!! }.average().takeIf { !it.isNaN() } ?: 35.7
        val lon0 = located.map { it.lon!! }.average().takeIf { !it.isNaN() } ?: 51.4
        val kx = METERS_PER_DEGREE_LAT * cos(Math.toRadians(lat0))
        val laidOut = network.stations.filter { it.mapX != null && it.mapY != null }
        isSchematic = laidOut.isNotEmpty() && laidOut.size >= network.stations.size * 0.8
        points = if (isSchematic) {
            laidOut.associate { it.id to Offset((it.mapX!! * UNIT).toFloat(), (it.mapY!! * UNIT).toFloat()) }
        } else {
            located.associate {
                it.id to Offset(((it.lon!! - lon0) * kx).toFloat(), (-(it.lat!! - lat0) * METERS_PER_DEGREE_LAT).toFloat())
            }
        }
        bounds = if (points.isEmpty()) Rect(-1f, -1f, 1f, 1f) else Rect(
            points.values.minOf { it.x }, points.values.minOf { it.y },
            points.values.maxOf { it.x }, points.values.maxOf { it.y },
        )
        coreBounds = if (points.size < 10) bounds else {
            val xs = points.values.map { it.x }.sorted()
            val ys = points.values.map { it.y }.sorted()
            fun pct(v: List<Float>, q: Float) = v[((v.size - 1) * q).toInt()]
            Rect(pct(xs, CORE_LOW), pct(ys, CORE_LOW), pct(xs, CORE_HIGH), pct(ys, CORE_HIGH))
        }
        // Both directions of a line share the same track: draw each piece once.
        val seen = HashSet<Triple<String, Int, Int>>()
        segments = network.routes.flatMap { route ->
            val color = network.lineById[route.lineId]?.color ?: 0xFF888888
            route.stationIds.zipWithNext().mapNotNull { (a, b) ->
                val key = Triple(route.lineId, minOf(a, b), maxOf(a, b))
                if (a in points && b in points && seen.add(key)) {
                    val bends = if (isSchematic) network.trackBends[TrackKey(route.lineId, minOf(a, b), maxOf(a, b))] else null
                    val via = bends.orEmpty().map { (x, y) -> Offset((x * UNIT).toFloat(), (y * UNIT).toFloat()) }
                    MapSegment(route.lineId, color, minOf(a, b), maxOf(a, b), via)
                } else null
            }
        }
    }

    /** Every straight piece of every track, bends included (for drawing and label avoidance). */
    fun polyline(s: MapSegment): List<Offset> {
        val a = points[s.from] ?: return emptyList()
        val b = points[s.to] ?: return emptyList()
        return listOf(a) + s.via + b
    }

    /**
     * Where to draw "you are here": at the current station, or part-way to the next one
     * while the train moves (assuming an average hop time).
     */
    fun markerPosition(estimate: Estimate, motionSince: Long, now: Long, hopMillis: Long = DEFAULT_HOP_MS): Offset? {
        val here = estimate.stationId?.let(points::get) ?: return null
        val next = estimate.nextStationId?.let(points::get)
        if (estimate.motion != MotionState.MOVING || next == null) return here
        val t = ((now - motionSince).toFloat() / hopMillis).coerceIn(0f, MAX_PROGRESS)
        return here + (next - here) * t
    }

    companion object {
        private const val METERS_PER_DEGREE_LAT = 110_540.0
        /** One schematic hop in world units - about one real hop in metres, so both modes zoom alike. */
        const val UNIT = 1_000.0
        const val DEFAULT_HOP_MS = 140_000L   // measured on the first rides
        private const val CORE_LOW = 0.08f
        private const val CORE_HIGH = 0.92f
        /** Never draw the marker *at* the next station before the engine confirms arrival. */
        private const val MAX_PROGRESS = 0.85f
    }
}
