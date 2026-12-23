package ir.metromax.ui.map

import androidx.compose.ui.geometry.Size

/**
 * The map can take its first camera only after it has a real size. A zero scale with a ready
 * size is the blank-map state seen on the phone: zoom and pan do nothing until the view is fitted.
 */
internal fun mapReadyToOpen(scale: Float, size: Size, coreScale: Float): Boolean =
    scale == 0f && coreScale > 0f && size.width > 0f && size.height > 0f

/** A later size (the trip card finishing layout) needs the same way fitted again. Tiny inset jitter is ignored. */
internal fun mapSizeChanged(previous: Size, next: Size): Boolean {
    if (previous.width <= 0f || previous.height <= 0f) return false
    if (next.width <= 0f || next.height <= 0f) return false
    return kotlin.math.abs(previous.width - next.width) >= SIZE_CHANGE_PX ||
        kotlin.math.abs(previous.height - next.height) >= SIZE_CHANGE_PX
}

private const val SIZE_CHANGE_PX = 8f
