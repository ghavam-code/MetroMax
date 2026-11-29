package ir.metromax.ui.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ir.metromax.model.GpsFix
import ir.metromax.sensors.GpsTracker
import kotlinx.coroutines.delay

/**
 * The phone's own position while the live map is on screen and nothing is tracked (owner, Nov 2026: outside the metro,
 * with GPS on, show where the user is). The receiver runs only while the screen is visible and [enabled]; it is asked
 * again every [periodMs] (so switching location on later is picked up) and stopped when the screen goes away. Without
 * the permission or with location off it simply yields nothing.
 */
@Composable
internal fun rememberPhoneFix(enabled: Boolean, periodMs: Long = PERIOD_MS): GpsFix? {
    val context = LocalContext.current.applicationContext
    val tracker = remember(context) { GpsTracker(context) }
    DisposableEffect(tracker) { onDispose { tracker.release() } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val fix by produceState<GpsFix?>(null, enabled, tracker, lifecycle) {
        if (!enabled) { tracker.stop(); value = null; return@produceState }
        try {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    while (true) {
                        tracker.setWanted(true)
                        // The same fix object means nothing changed: no recomposition.
                        value = tracker.latest
                        delay(periodMs)
                    }
                } finally {
                    tracker.stop()
                }
            }
        } finally {
            tracker.stop()
        }
    }
    return fix
}

private const val PERIOD_MS = 3_000L
