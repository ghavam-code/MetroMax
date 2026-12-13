package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where a station name goes, in world units: the text box starts at [origin] (its
 * top-left corner before rotation) and is rotated by [rotationDeg] around it.
 */
data class LabelPlacement(
    val origin: Offset,
    val rotationDeg: Float,
    val contentSize: Size,
    /** Local background bounds, extending under the badge up to the track centre. */
    val plate: Rect,
) {
    /** Scale the offset about the station with the same cap as the text, including west and rotated labels. */
    fun anchoredOrigin(station: Offset, ratio: Float): Offset =
        if (ratio == 1f) origin else station + (origin - station) * ratio
}

/**
 * Greedy label placement, done once per network: every station tries up to eight
 * spots (sides, above/below, and 45-degree slanted like printed metro maps) and takes
 * the first one that hits no other label, track or station. Pure geometry - testable.
 */
class LabelPlacer(
    private val points: Map<Int, Offset>,
    private val segments: List<Pair<Offset, Offset>>,
    /** Distance from the station centre to the label (world units). */
    private val gap: (Int) -> Float,
    /** Station dot radius used as an obstacle (world units). */
    private val dotRadius: Float,
) {
    private enum class Spot(val rotation: Float) {
        E(0f), W(0f), N(0f), S(0f), NE(-45f), SW(-45f), SE(
            45f
        ),
        NW(45f)
    }

    private class Box(val corners: List<Offset>) {
        val minX = corners.minOf { it.x }
        val maxX = corners.maxOf { it.x }
        val minY = corners.minOf { it.y }
        val maxY = corners.maxOf { it.y }
        fun boundsOverlap(o: Box) = minX < o.maxX && o.minX < maxX && minY < o.maxY && o.minY < maxY
    }

    private val obstacles: List<Box> = buildList {
        segments.forEach { (a, b) -> add(Box(listOf(a, b))) }
        points.values.forEach { p ->
            add(
                Box(
                    listOf(
                        p + Offset(-dotRadius, -dotRadius), p + Offset(dotRadius, -dotRadius),
                        p + Offset(dotRadius, dotRadius), p + Offset(-dotRadius, dotRadius)
                    )
                )
            )
        }
    }

    /** @param sizes unrotated label size per station (world units). [order] = placement priority. */
    fun place(sizes: Map<Int, Size>, order: List<Int>): Map<Int, LabelPlacement> {
        val placed = mutableListOf<Box>()
        val result = HashMap<Int, LabelPlacement>()
        for (id in order) {
            val p = points[id] ?: continue
            val size = sizes[id] ?: continue
            var best: Pair<LabelPlacement, Box>? = null
            var bestHits = Int.MAX_VALUE
            for (spot in preferredSpots(id)) {
                val (placement, box) = candidate(p, size, spot, gap(id))
                val hits =
                    placed.count { overlaps(it, box) } * 3 + obstacles.count { overlaps(it, box) }
                if (hits < bestHits) {
                    bestHits = hits
                    best = placement to box
                    if (hits == 0) break
                }
            }
            best?.let { (placement, box) ->
                result[id] = placement
                placed += box
            }
        }
        return result
    }

    /** Labels sit beside a line, never along it: order the spots by the local track direction. */
    private fun preferredSpots(id: Int): List<Spot> {
        val p = points[id] ?: return Spot.entries
        var dx = 0f
        var dy = 0f
        for ((a, b) in segments) {
            val other = when (p) {
                a -> b; b -> a; else -> continue
            }
            dx += abs(other.x - p.x)
            dy += abs(other.y - p.y)
        }
        return when {
            dx > 2 * dy -> listOf(
                Spot.N,
                Spot.S,
                Spot.NE,
                Spot.SW,
                Spot.SE,
                Spot.NW,
                Spot.E,
                Spot.W
            )

            dy > 2 * dx -> listOf(
                Spot.E,
                Spot.W,
                Spot.NE,
                Spot.NW,
                Spot.SE,
                Spot.SW,
                Spot.N,
                Spot.S
            )

            else -> listOf(Spot.E, Spot.W, Spot.N, Spot.S, Spot.NE, Spot.SW, Spot.SE, Spot.NW)
        }
    }

    private fun candidate(
        p: Offset,
        size: Size,
        spot: Spot,
        gap: Float
    ): Pair<LabelPlacement, Box> {
        val w = size.width
        val h = size.height
        val rad = Math.toRadians(spot.rotation.toDouble())
        val u = Offset(cos(rad).toFloat(), sin(rad).toFloat())     // along the text
        val v = Offset(-u.y, u.x)                                  // down the text
        // Where the text line starts (vertical middle of the box).
        val start = when (spot) {
            Spot.E -> p + Offset(gap, 0f)
            Spot.W -> p + Offset(-gap - w, 0f)
            Spot.N -> p + Offset(-w / 2, -gap - h / 2)
            Spot.S -> p + Offset(-w / 2, gap + h / 2)
            Spot.NE, Spot.SE -> p + u * gap
            Spot.SW, Spot.NW -> p - u * (gap + w)
        }
        val origin = start - v * (h / 2)
        val box = Box(listOf(origin, origin + u * w, origin + u * w + v * h, origin + v * h))
        // Only the padded name is an obstacle. The shared end sits under our own station.
        val plate = when (spot) {
            Spot.E, Spot.NE, Spot.SE -> Rect(-gap, 0f, w, h)
            Spot.W, Spot.NW, Spot.SW -> Rect(0f, 0f, w + gap, h)
            Spot.N -> Rect(0f, 0f, w, h + gap)
            Spot.S -> Rect(0f, -gap, w, h)
        }
        return LabelPlacement(origin, spot.rotation, size, plate) to box
    }

    private fun overlaps(a: Box, b: Box): Boolean {
        if (!a.boundsOverlap(b)) return false
        return !separated(a.corners, b.corners) && !separated(b.corners, a.corners)
    }

    /** Separating-axis test using the edge normals of [shape]. */
    private fun separated(shape: List<Offset>, other: List<Offset>): Boolean {
        val n = shape.size
        val edges = if (n == 2) 1 else n
        for (i in 0 until edges) {
            val e = shape[(i + 1) % n] - shape[i]
            val axis = Offset(-e.y, e.x)
            val (minA, maxA) = project(shape, axis)
            val (minB, maxB) = project(other, axis)
            if (maxA <= minB || maxB <= minA) return true
        }
        return false
    }

    private fun project(shape: List<Offset>, axis: Offset): Pair<Float, Float> {
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        for (c in shape) {
            val d = c.x * axis.x + c.y * axis.y
            if (d < min) min = d
            if (d > max) max = d
        }
        return min to max
    }
}
