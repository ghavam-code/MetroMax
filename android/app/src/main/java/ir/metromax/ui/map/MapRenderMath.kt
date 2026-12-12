package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.round

/** Record a padded viewport. Only crossing its half-step boundary needs a new display list. */
internal fun renderAnchor(offset: Offset, padding: Float): Offset {
    if (padding <= 0f) return offset
    val step = 2f * padding
    return Offset(round(offset.x / step).toInt() * step, round(offset.y / step).toInt() * step)
}

/** A cached road bitmap already has a margin. Keep a little in reserve for the next drag. */
internal fun coversPan(origin: Offset, offset: Offset, margin: Float): Boolean =
    abs(origin.x - offset.x) <= margin * 0.6f && abs(origin.y - offset.y) <= margin * 0.6f

/** Include horizontal and vertical zero-area bounds and segments that span the whole screen. */
internal fun Rect.intersectsTrack(track: Rect): Boolean =
    track.right >= left && track.left <= right && track.bottom >= top && track.top <= bottom

/** Geometric zoom feels even across city and street scales. The same fraction for
 * translation keeps a double-tap's pivot fixed throughout the flight. */
internal fun cameraAt(from: ViewPlacement, to: ViewPlacement, progress: Float): ViewPlacement {
    if (progress <= 0f) return from
    if (progress >= 1f) return to
    val ratio = to.scale / from.scale
    val t = if (abs(ratio - 1f) < 0.001f) progress else
        ((Math.pow(ratio.toDouble(), progress.toDouble()) - 1.0) / (ratio - 1f)).toFloat()
    return ViewPlacement(
        from.scale + (to.scale - from.scale) * t,
        from.offset + (to.offset - from.offset) * t
    )
}

/** Reuse the same recording for a zoom step. Always scale up, so no edge becomes exposed. */
internal fun recordingScale(scale: Float, minimum: Float): Float {
    var level = minimum
    if (level <= 0f) return scale
    while (level * 1.75f <= scale) level *= 1.75f
    return minOf(level, scale)
}
