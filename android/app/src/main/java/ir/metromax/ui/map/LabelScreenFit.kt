package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.cos
import kotlin.math.sin

/**
 * Screen box of a station name after the same scale and rotation [drawStations] uses, and the
 * smallest shift that keeps that box inside the visible map. Horizontal and turned names share
 * this path so a long English name is not clipped only because it sits at 45 degrees.
 */
internal object LabelScreenFit {

    /** Axis-aligned box of the four plate corners after rotation around [origin] and [scale]. */
    fun bounds(origin: Offset, rotationDeg: Float, plate: Rect, scale: Float): Rect {
        val corners = corners(origin, rotationDeg, plate, scale)
        var minX = corners[0].x
        var maxX = corners[0].x
        var minY = corners[0].y
        var maxY = corners[0].y
        for (i in 1 until corners.size) {
            val p = corners[i]
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        return Rect(minX, minY, maxX, maxY)
    }

    /**
     * New drawing origin after the least translation that puts the plate inside [clip].
     * A name whose station and plate both miss the clip stays put, so an off-screen label is
     * not pulled onto the map. Applying the result again does not move it further.
     */
    fun fittedOrigin(
        origin: Offset,
        rotationDeg: Float,
        plate: Rect,
        scale: Float,
        clip: Rect,
        station: Offset,
    ): Offset {
        if (!origin.isFinite() || !station.isFinite() || !scale.isFinite() || scale == 0f) return origin
        if (!clip.hasArea()) return origin
        val box = bounds(origin, rotationDeg, plate, scale)
        if (!box.isFinite()) return origin
        if (!box.overlaps(clip) && !clip.contains(station)) return origin
        val shift = shiftInto(box, clip)
        if (shift == Offset.Zero) return origin
        return origin + shift
    }

    /** Visible part of the padded recording canvas, in the canvas's own pixels. */
    fun visibleClip(pad: Float, zoom: Float, delta: Offset, viewWidth: Float, viewHeight: Float): Rect {
        if (!pad.isFinite() || !zoom.isFinite() || zoom == 0f || !delta.isFinite()) {
            return Rect(0f, 0f, viewWidth, viewHeight)
        }
        if (viewWidth <= 0f || viewHeight <= 0f) return Rect.Zero
        return Rect(
            pad - delta.x / zoom,
            pad - delta.y / zoom,
            pad + (viewWidth - delta.x) / zoom,
            pad + (viewHeight - delta.y) / zoom,
        )
    }

    private fun corners(origin: Offset, rotationDeg: Float, plate: Rect, scale: Float): Array<Offset> {
        val rad = Math.toRadians(rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        fun map(x: Float, y: Float): Offset {
            val sx = x * scale
            val sy = y * scale
            return Offset(origin.x + sx * c - sy * s, origin.y + sx * s + sy * c)
        }
        return arrayOf(
            map(plate.left, plate.top),
            map(plate.right, plate.top),
            map(plate.right, plate.bottom),
            map(plate.left, plate.bottom),
        )
    }

    /** Same inset for an already axis-aligned box, used by neighbourhood names. */
    fun fittedBox(box: Rect, clip: Rect, anchor: Offset): Rect {
        if (!box.isFinite() || !clip.hasArea() || !anchor.isFinite()) return box
        if (!box.overlaps(clip) && !clip.contains(anchor)) return box
        return box.translate(shiftInto(box, clip))
    }

    private fun shiftInto(box: Rect, clip: Rect): Offset {
        val dx = when {
            box.width >= clip.width -> clip.center.x - box.center.x
            box.left < clip.left -> clip.left - box.left
            box.right > clip.right -> clip.right - box.right
            else -> 0f
        }
        val dy = when {
            box.height >= clip.height -> clip.center.y - box.center.y
            box.top < clip.top -> clip.top - box.top
            box.bottom > clip.bottom -> clip.bottom - box.bottom
            else -> 0f
        }
        return Offset(dx, dy)
    }

    private fun Offset.isFinite() = x.isFinite() && y.isFinite()
    private fun Rect.isFinite() = left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()
    private fun Rect.hasArea() = isFinite() && width > 0f && height > 0f
}
