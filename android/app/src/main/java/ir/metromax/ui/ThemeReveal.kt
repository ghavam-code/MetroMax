package ir.metromax.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ir.metromax.data.settings.ThemeMode
import ir.metromax.ui.components.LocalReducedMotion
import ir.metromax.ui.theme.LocalBoard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.hypot

private class Reveal(val old: ImageBitmap, val center: Offset, val dark: Boolean) {
    val progress = Animatable(0f)
    val mask = Path()
}

internal class ThemeReveal(val modifier: Modifier, val choose: (ThemeMode, Offset) -> Unit)

/** Keep a single live screen. Only a manual change while the drawer is open needs an old frame. */
@Composable
internal fun rememberThemeReveal(open: Boolean, apply: (ThemeMode) -> Unit): ThemeReveal {
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val dark = LocalBoard.current.dark
    val systemDark = isSystemInDarkTheme()
    val reduced = LocalReducedMotion.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    var reveal by remember { mutableStateOf<Reveal?>(null) }
    var capture by remember { mutableStateOf<Job?>(null) }
    fun clear() {
        capture?.cancel()
        reveal = null
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { clear() }
    LaunchedEffect(open, reduced, reveal, dark) {
        val transition = reveal ?: return@LaunchedEffect
        if (!open || reduced) {
            reveal = null
        } else if (dark == transition.dark) {
            transition.progress.animateTo(1f, tween(440))
            reveal = null
        } else {
            // A failed preference write must never leave the old frame covering the drawer.
            kotlinx.coroutines.delay(750)
            reveal = null
        }
    }
    val modifier = if (!open || reduced) Modifier else Modifier
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawWithContent {
            val transition = reveal
            if (transition == null) {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            } else {
                drawContent()
                val center = transition.center
                val reach = hypot(
                    maxOf(center.x, size.width - center.x),
                    maxOf(center.y, size.height - center.y)
                )
                val t = transition.progress.value
                transition.mask.reset()
                transition.mask.addOval(Rect(center, reach * t))
                clipPath(transition.mask, ClipOp.Difference) {
                    drawImage(transition.old, alpha = 1f - t * t * t)
                }
            }
        }
    return ThemeReveal(modifier) { mode, center ->
        clear()
        val target = when (mode) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
        }
        if (!open || reduced || target == dark || layer.size.width <= 0 || layer.size.height <= 0 ||
            layer.size.width.toLong() * layer.size.height > 4_500_000L
        ) {
            apply(mode)
        } else {
            capture = scope.launch {
                val image = try {
                    layer.toImageBitmap()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } catch (_: OutOfMemoryError) {
                    null
                }
                if (image != null) reveal = Reveal(image, center - origin, target)
                apply(mode)
            }
        }
    }
}
