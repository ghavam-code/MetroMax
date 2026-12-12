package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import ir.metromax.model.SignPlacement
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where a terminus's countdown sign goes and how it is turned (owner, Nov 2026): off the line, its point showing the
 * way the train leaves, fixed to its station like a name. Pure screen arithmetic, in pixels.
 *
 * By default the sign lies along the way out (turned, its text kept upright): beyond the line's end when the station
 * ends this line alone, else beside the line. A city's [SignPlacement]s override that for single stations.
 */
internal object TerminalSign {

    /** A placed sign: the plate of [size] centred at [centre], turned [angleDeg], pointing right before turning when [right]. */
    data class Placed(val centre: Offset, val size: Size, val angleDeg: Float, val right: Boolean) {
        /** The screen box it covers (after turning), for keeping signs apart. */
        val bounds: Rect
            get() {
                val a = Math.toRadians(angleDeg.toDouble())
                val ex = (abs(cos(a)) * size.width / 2 + abs(sin(a)) * size.height / 2).toFloat()
                val ey = (abs(sin(a)) * size.width / 2 + abs(cos(a)) * size.height / 2).toFloat()
                return Rect(centre.x - ex, centre.y - ey, centre.x + ex, centre.y + ey)
            }

        /** The unturned plate; draw it rotated by [angleDeg] about [centre]. */
        val plate: Rect get() = Rect(centre - Offset(size.width / 2, size.height / 2), size)
    }

    /**
     * Places the [stack]-th sign (0 = first) of a station at [station] whose trains leave along [leaving] (unit vector,
     * screen). [gap] separates the sign from the dot; [nudge] (pixels) moves an overridden sign further down.
     */
    fun place(
        station: Offset,
        leaving: Offset,
        beyondEnd: Boolean,
        override: SignPlacement.Mode?,
        size: Size,
        gap: Float,
        nudge: Float = 0f,
        stack: Int = 0,
        shiftRight: Float = 0f,
    ): Placed = placeAt(
        station + Offset(shiftRight, 0f),
        leaving,
        beyondEnd,
        override,
        size,
        gap,
        nudge,
        stack
    )

    private fun placeAt(
        station: Offset,
        leaving: Offset,
        beyondEnd: Boolean,
        override: SignPlacement.Mode?,
        size: Size,
        gap: Float,
        nudge: Float,
        stack: Int,
    ): Placed {
        val way = if (leaving == Offset.Zero) Offset(1f, 0f) else leaving
        val right = way.x >= 0f
        val step = (size.height + gap) * stack
        return when (override) {
            SignPlacement.Mode.BELOW ->
                Placed(station + Offset(0f, gap + size.height / 2 + nudge + step), size, 0f, right)

            SignPlacement.Mode.ABOVE ->
                Placed(
                    station - Offset(0f, gap + size.height / 2 + step) + Offset(0f, nudge),
                    size,
                    0f,
                    right
                )
            // Left of the station, its point towards it (Allameh Ja'fari: owner, Nov 2026).
            SignPlacement.Mode.LEFT ->
                Placed(
                    station + Offset(-(gap + size.width / 2), nudge + step),
                    size,
                    0f,
                    right = true
                )

            SignPlacement.Mode.FLAT_BESIDE -> {
                val out = Offset(-way.y, way.x)
                val reach = gap + abs(out.x) * size.width / 2 + abs(out.y) * size.height / 2
                Placed(station + out * reach + Offset(0f, nudge + step), size, 0f, right)
            }

            null -> {
                // Along the way out; the text stays upright, so a sign leaving leftwards is turned half round less.
                val angle = Math.toDegrees(atan2(way.y.toDouble(), way.x.toDouble())).toFloat()
                    .let { if (right) it else it - 180f }
                val across = Offset(-way.y, way.x)
                val centre = if (beyondEnd) station - way * (gap + size.width / 2) + across * step
                else station + across * (gap + size.height / 2 + step)
                Placed(centre, size, angle, right)
            }
        }
    }

    /**
     * The places to try for a sign, best first: the given one ([place] with [override]); for a later sign of a station
     * placed below or above it, also beside the first sign (left, then right: Sadeghiyeh's two signs stay below); then
     * level ones in the eight directions around the station (below, above, the sides, the corners), each next to it and then a step further.
     * [TerminalClockLayer] takes the first that covers no name, no sign and no track.
     */
    fun candidates(
        station: Offset,
        leaving: Offset,
        beyondEnd: Boolean,
        override: SignPlacement.Mode?,
        size: Size,
        gap: Float,
        nudge: Float = 0f,
        stack: Int = 0,
        shiftRight: Float = 0f,
    ): List<Placed> {
        val first =
            place(station, leaving, beyondEnd, override, size, gap, nudge, stack, shiftRight)
        val level = override == SignPlacement.Mode.BELOW || override == SignPlacement.Mode.ABOVE
        val beside = if (level && stack > 0) {
            val row = place(station, leaving, beyondEnd, override, size, gap, nudge, 0, shiftRight)
            val side = (size.width + gap) * stack
            listOf(-side, side).map { row.copy(centre = row.centre + Offset(it, 0f)) }
        } else emptyList()
        val right = (if (leaving == Offset.Zero) Offset(1f, 0f) else leaving).x >= 0f
        val around = AROUND.flatMap { dir ->
            listOf(1f, 2.5f).map { far ->
                val reach = gap * far + abs(dir.x) * size.width / 2 + abs(dir.y) * size.height / 2
                Placed(station + dir * reach, size, 0f, right)
            }
        }.sortedBy { (it.centre - station).getDistance() }
        return listOf(first) + beside + around
    }

    /** Below, above, left, right, then the corners (unit vectors, screen y down). */
    private val AROUND: List<Offset> = run {
        val d = 0.7071f
        listOf(
            Offset(0f, 1f), Offset(0f, -1f), Offset(-1f, 0f), Offset(1f, 0f),
            Offset(-d, d), Offset(d, d), Offset(-d, -d), Offset(d, -d)
        )
    }

    /** Whether the segment [a]-[b] crosses or lies in [box] (a track under a sign). */
    fun crosses(a: Offset, b: Offset, box: Rect): Boolean {
        if (box.contains(a) || box.contains(b)) return true
        // Liang-Barsky clipping of the segment against the box.
        var t0 = 0f
        var t1 = 1f
        val dx = b.x - a.x
        val dy = b.y - a.y
        val p = floatArrayOf(-dx, dx, -dy, dy)
        val q = floatArrayOf(a.x - box.left, box.right - a.x, a.y - box.top, box.bottom - a.y)
        for (i in 0 until 4) {
            if (p[i] == 0f) {
                if (q[i] < 0f) return false; continue
            }
            val t = q[i] / p[i]
            if (p[i] < 0f) {
                if (t > t1) return false; if (t > t0) t0 = t
            } else {
                if (t < t0) return false; if (t < t1) t1 = t
            }
        }
        return t0 <= t1
    }

    /** A signpost on [box] (unturned): a plate with a point of [tip] on the side the train leaves to. */
    fun outline(box: Rect, right: Boolean, tip: Float): Path = Path().apply {
        if (right) {
            moveTo(box.left, box.top)
            lineTo(box.right - tip, box.top)
            lineTo(box.right, box.center.y)
            lineTo(box.right - tip, box.bottom)
            lineTo(box.left, box.bottom)
        } else {
            moveTo(box.right, box.top)
            lineTo(box.left + tip, box.top)
            lineTo(box.left, box.center.y)
            lineTo(box.left + tip, box.bottom)
            lineTo(box.right, box.bottom)
        }
        close()
    }
}
