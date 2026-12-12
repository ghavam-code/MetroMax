package ir.metromax.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ir.metromax.ui.components.rememberPulse

/**
 * The pulsing "you are here" and our own train: the two marks may sit on top of each other
 * only when both agree (train about where the cells put us). The halo is drawn once into a
 * small layer of its own and the pulse only scales and fades that layer, so a pulse frame
 * redraws nothing - the GPU moves one small texture. The dot and the train redraw only when
 * they move.
 */
@Composable
internal fun BoxScope.MarkerLayer(
    scaleNow: () -> Float,
    offsetNow: () -> Offset,
    marker: () -> Offset,
    hasMarker: Boolean,
    pulsing: Boolean,
    heading: Offset,
    ownPosition: TrackPoint?,
    ownColor: Color?,
    dot: Color,
    gpsPoint: Offset? = null,
) {
    // The GPS dot (a BRT stop): its own colour, and it pulses for as long as it is shown.
    val gpsPulse = rememberPulse(gpsPoint != null, periodMs = 1_200, everyMs = PULSE_EVERY_MS)
    if (gpsPoint != null) {
        val density = LocalDensity.current
        val (base, grow) = with(density) { MARKER_DOT.toPx() to HALO_GROW.toPx() }
        Box(
            Modifier
                .align(AbsoluteAlignment.TopLeft)
                .size(with(density) { ((base + grow) * 2).toDp() })
                .graphicsLayer {
                    val c = gpsPoint * scaleNow() + offsetNow()
                    translationX = c.x - size.width / 2
                    translationY = c.y - size.height / 2
                    val p = gpsPulse.value
                    val s = (base + grow * p) / (base + grow)
                    scaleX = s
                    scaleY = s
                    alpha = 1 - p
                }
                .drawBehind { drawCircle(GPS_COLOR.copy(alpha = 0.5f)) },
        )
    }
    // Not pulsing: a still halo of the same size and look.
    val pulse = rememberPulse(hasMarker && pulsing, rest = HALO_REST, everyMs = PULSE_EVERY_MS)
    if (hasMarker) {
        val density = LocalDensity.current
        val (base, grow) = with(density) { MARKER_DOT.toPx() to HALO_GROW.toPx() }
        val halo = dot.copy(alpha = 0.45f)
        Box(
            Modifier
                .align(AbsoluteAlignment.TopLeft)
                .size(with(density) { ((base + grow) * 2).toDp() })
                .graphicsLayer {
                    val c = marker() * scaleNow() + offsetNow()
                    translationX = c.x - size.width / 2
                    translationY = c.y - size.height / 2
                    val p = pulse.value
                    val s = (base + grow * p) / (base + grow)
                    scaleX = s
                    scaleY = s
                    alpha = 1 - p
                }
                .drawBehind { drawCircle(halo) },
        )
    }
    val outline = trainOutline(MaterialTheme.colorScheme.surface)
    Canvas(Modifier
        .fillMaxSize()
        .graphicsLayer()) {
        val o = offsetNow()
        val toScreen = { p: Offset -> p * scaleNow() + o }
        val m = marker()
        val together =
            hasMarker && ownPosition != null && (ownPosition.position - m).getDistance() <= OWN_TRAIN_SNAP
        if (ownPosition != null && ownColor != null && !together) {
            drawTrain(
                toScreen(ownPosition.position),
                ownPosition.direction,
                10.dp.toPx(),
                ownColor,
                own = true,
                outline = outline
            )
        }
        gpsPoint?.let { g ->
            val gc = toScreen(g)
            drawCircle(Color.White, 8.dp.toPx(), gc)
            drawCircle(GPS_COLOR, 6.dp.toPx(), gc)
        }
        if (!hasMarker) return@Canvas
        val c = toScreen(m)
        val base = MARKER_DOT.toPx()
        if (together && ownColor != null) {
            drawTrain(
                c,
                heading.takeIf { it != Offset.Zero } ?: ownPosition.direction,
                14.dp.toPx(),
                ownColor,
                own = true,
                outline = outline)
            drawCircle(Color.White, 5.dp.toPx(), c)
            drawCircle(dot, 4.dp.toPx(), c)
        } else {
            drawCircle(Color.White, base + 2.dp.toPx(), c)
            drawCircle(dot, base, c)
        }
    }
}
