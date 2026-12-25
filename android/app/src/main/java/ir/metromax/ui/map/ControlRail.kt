package ir.metromax.ui.map

import androidx.compose.ui.geometry.Rect

/**
 * Where the zoom rail sits in the map. [Alignment.BottomStart] puts it on the left in LTR and on
 * the right in RTL; this is the same geometry so a JVM test can check both directions.
 */
internal fun controlRailBounds(
    viewWidth: Float,
    viewHeight: Float,
    railWidth: Float,
    railHeight: Float,
    pad: Float,
    rtl: Boolean,
): Rect {
    val left = if (rtl) viewWidth - pad - railWidth else pad
    val top = viewHeight - pad - railHeight
    return Rect(left, top, left + railWidth, top + railHeight)
}
