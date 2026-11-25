package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

/*
 * The map's screen arithmetic, with nothing from Compose's runtime or Android in it, so it can be tested on the JVM.
 * A world point p is drawn at `offset + p * scale` (scale = pixels per world unit).
 */

/** The scale at which [bounds] fills the screen (with a tenth of room); 0 while the screen has no size yet. */
internal fun fitScale(bounds: Rect, size: Size): Float {
    if (size.width <= 0 || size.height <= 0) return 0f
    val w = bounds.width.coerceAtLeast(1f)
    val h = bounds.height.coerceAtLeast(1f)
    return minOf(size.width / w, size.height / h) * 0.9f
}

/** The smallest rectangle holding both. */
internal fun unionOf(a: Rect, b: Rect) = Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))

/**
 * Limits a hand pan to the map's extent [bounds]: the screen's centre stays inside it, so its edge can be brought to
 * the middle of the screen and no further - at least half the screen always shows the map, never only empty space
 * past the city (owner, Nov 2026). Following the person does not use it.
 */
internal fun clampView(offset: Offset, scale: Float, size: Size, bounds: Rect): Offset {
    fun axis(value: Float, low: Float, high: Float, viewLength: Float) =
        value.coerceIn(viewLength / 2 - high * scale, viewLength / 2 - low * scale)
    return Offset(
        axis(offset.x, bounds.left, bounds.right, size.width),
        axis(offset.y, bounds.top, bounds.bottom, size.height),
    )
}

/** Zooms by [factor] around the screen's centre; [apply] gets the new scale and the offset that keeps the centre still. */
internal inline fun zoomBy(
    factor: Float, size: Size, min: Float, max: Float, scale: Float, offset: Offset,
    apply: (Float, Offset) -> Unit,
) {
    val center = Offset(size.width / 2, size.height / 2)
    val newScale = (scale * factor).coerceIn(min, max)
    apply(newScale, center - (center - offset) * (newScale / scale))
}

/** The offset that puts the world point [target] at the follow anchor: centred sideways, two thirds down the screen. */
internal fun followOffset(target: Offset, scale: Float, size: Size): Offset =
    Offset(size.width / 2, size.height * FOLLOW_ANCHOR_Y) - target * scale
