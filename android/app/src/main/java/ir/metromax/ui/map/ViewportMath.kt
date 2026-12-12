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
internal fun unionOf(a: Rect, b: Rect) = Rect(
    minOf(a.left, b.left),
    minOf(a.top, b.top),
    maxOf(a.right, b.right),
    maxOf(a.bottom, b.bottom)
)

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

/**
 * The smallest zoom: the whole network, or on the city map the whole box the city's streets cover ([panBoxScale]) when
 * that is wider, so a small network (Shiraz, Isfahan, Tabriz) can be seen in its city.
 */
internal fun minZoom(geographic: Boolean, fitScale: Float, panBoxScale: Float): Float =
    if (geographic && panBoxScale > 0f) minOf(fitScale, panBoxScale) else fitScale

/** How far the view may zoom ([min], [max]) and pan ([panBounds]). */
data class ViewLimits(val min: Float, val max: Float, val panBounds: Rect)

/** A zoom and where the world's origin is on screen. */
data class ViewPlacement(val scale: Float, val offset: Offset)

/**
 * The first view of a map, once it has a size. [fitBounds] (a trip's way) is shown whole; otherwise the city map opens
 * on the city's own start ([startAt] at [startScale]: Tehran's centre square) or, without one, on the whole network;
 * the schematic map on its core, zoomed in until names can be read ([readableScale]) when they are on. The start
 * point goes to the middle of the phone's screen, not of the map area (which starts under the title bar).
 */
internal fun openingView(
    size: Size, windowHeight: Int, canvasTop: Float, geographic: Boolean, namesOn: Boolean,
    fitBounds: Rect?, bounds: Rect, coreBounds: Rect, startAt: Offset?, startScale: Float?,
    fitScale: Float, coreScale: Float, readableScale: Float,
): ViewPlacement {
    val scale = when {
        fitBounds != null -> coreScale
        geographic && startAt != null && startScale != null -> startScale
        geographic -> fitScale
        namesOn -> maxOf(coreScale, readableScale)
        else -> coreScale
    }
    val openAt = if (fitBounds == null && geographic) startAt else null
    val middle = if (openAt != null && windowHeight > 0) Offset(
        size.width / 2,
        windowHeight / 2f - canvasTop
    ) else Offset(size.width / 2, size.height / 2)
    // A city without a start square (Mashhad, ...): its whole network in the middle.
    val whole = if (geographic && startAt == null) bounds else coreBounds
    return ViewPlacement(scale, middle - (openAt ?: (fitBounds ?: whole).center) * scale)
}

