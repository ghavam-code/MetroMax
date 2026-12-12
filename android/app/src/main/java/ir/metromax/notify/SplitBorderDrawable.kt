package ir.metromax.notify

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * A rounded card whose border is split into equal parts, one per colour, side by side (owner, Dec 2026: an
 * interchange such as Mohammadieh shows both its lines, red and purple, not the first one only). One colour is a
 * plain border.
 */
class SplitBorderDrawable(
    private val colors: List<Int>,
    private val fill: Int,
    private val strokePx: Float,
    private val radiusPx: Float,
) : Drawable() {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val inside = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
    private val outer = RectF()
    private val inner = RectF()
    private val path = Path()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        outer.set(bounds)
        inner.set(
            outer.left + strokePx,
            outer.top + strokePx,
            outer.right - strokePx,
            outer.bottom - strokePx
        )
        ring.shader = if (colors.size < 2) null else LinearGradient(
            outer.left,
            0f,
            outer.right,
            0f,
            hardStops(colors),
            hardPositions(colors.size),
            Shader.TileMode.CLAMP,
        )
        ring.color = colors.firstOrNull() ?: fill
        // The border alone (a ring), so the card's see-through fill does not show the colours under it.
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRoundRect(outer, radiusPx, radiusPx, Path.Direction.CW)
        path.addRoundRect(
            inner,
            (radiusPx - strokePx).coerceAtLeast(0f),
            (radiusPx - strokePx).coerceAtLeast(0f),
            Path.Direction.CW
        )
    }

    override fun draw(canvas: Canvas) {
        val r = (radiusPx - strokePx).coerceAtLeast(0f)
        canvas.drawRoundRect(inner, r, r, inside)
        canvas.drawPath(path, ring)
    }

    /** The card's shape, so its shadow (elevation) is drawn as before. */
    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, radiusPx)
    }

    override fun setAlpha(alpha: Int) {
        ring.alpha = alpha
        inside.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        ring.colorFilter = colorFilter
        inside.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** Each colour twice, so the gradient jumps from one to the next instead of blending. */
        internal fun hardStops(colors: List<Int>): IntArray =
            colors.flatMap { listOf(it, it) }.toIntArray()

        internal fun hardPositions(n: Int): FloatArray =
            (0 until n).flatMap { i -> listOf(i.toFloat() / n, (i + 1).toFloat() / n) }
                .toFloatArray()
    }
}
