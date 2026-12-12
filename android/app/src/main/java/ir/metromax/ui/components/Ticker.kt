package ir.metromax.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * The current time, refreshed every [periodMs] - but only while the screen is visible.
 * Plain `produceState` loops kept ticking with the app in the background and made Compose
 * rebuild the map twice a second for nobody (8 % of a core, Nov 2026 profile). Ticks are
 * aligned to the period so several tickers on one screen fire together.
 */
@Composable
fun rememberNow(periodMs: Long): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), periodMs, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(periodMs - System.currentTimeMillis() % periodMs)
            }
        }
    }
}

/** True when nothing should move; computed once at the root by [ProvideReducedMotion]. */
val LocalReducedMotion = compositionLocalOf { false }

/** Provides [LocalReducedMotion]: animations switched off in the phone's settings. */
@Composable
fun ProvideReducedMotion(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Re-read each time the screen comes back (the user may have changed it meanwhile).
    val animationsOff by produceState(animationsOff(context), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { value = animationsOff(context) }
    }
    CompositionLocalProvider(LocalReducedMotion provides animationsOff, content = content)
}

private fun animationsOff(context: Context): Boolean =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }
        .getOrDefault(false)

/**
 * A 0..1 pulse phase for "you are here"-style marks: [fps] frames a second and only while
 * [active], visible and motion is allowed (see [LocalReducedMotion]), else [rest]. A 60 fps
 * infinite animation made the system re-render the whole window every frame (RenderThread
 * 41 % + main 25 % of a core with the map open, Nov 2026); 6 fps reads the same for a slow pulse.
 * Read [State.value] only while drawing, so a pulse redraws and never recomposes.
 * [everyMs] longer than [periodMs] makes it one beat and then a rest (every frame of a pulse costs the
 * whole window a redraw: 9 frames a second kept a core at 19 % with the map open, Nov 2026).
 */
@Composable
fun rememberPulse(
    active: Boolean,
    periodMs: Long = 1_600,
    fps: Int = 6,
    rest: Float = 0f,
    everyMs: Long = periodMs
): State<Float> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val run = active && !LocalReducedMotion.current
    return produceState(rest, run, periodMs, fps, rest, everyMs, lifecycle) {
        if (!run) {
            value = rest; return@produceState
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val frame = 1_000L / fps
            val every = maxOf(everyMs, periodMs)
            while (true) {
                val t = System.currentTimeMillis() % every
                if (t < periodMs) {
                    value = t / periodMs.toFloat()
                    delay(frame)
                } else {
                    // Between two beats nothing changes on screen: no frame is asked for.
                    value = rest
                    delay(every - t)
                }
            }
        }
    }
}
