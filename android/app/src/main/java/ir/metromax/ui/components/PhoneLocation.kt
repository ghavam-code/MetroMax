package ir.metromax.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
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
 * The phone's own position while a page that needs it is on screen and nothing is tracked (owner, Nov 2026: outside the metro,
 * with GPS on, show where the user is). The receiver runs only while the screen is visible and [enabled]; it is asked
 * again every [periodMs] (so switching location on later is picked up) and stopped when the screen goes away. Without
 * the permission or with location off it simply yields nothing.
 */
@Composable
internal fun rememberPhoneFix(
    enabled: Boolean,
    maxAgeMs: Long,
    periodMs: Long = PERIOD_MS
): GpsFix? {
    val context = LocalContext.current.applicationContext
    // One receiver for the whole process: leaving the live page only stops it, so coming back keeps its last fix
    // instead of starting over without a dot (owner, Nov 2026).
    val tracker = remember(context) { PhoneGps.get(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val fix by produceState<GpsFix?>(null, enabled, tracker, lifecycle, maxAgeMs) {
        if (!enabled) {
            tracker.stop(); value = null; return@produceState
        }
        try {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    while (true) {
                        tracker.setWanted(true)
                        // The same fix object means nothing changed: no recomposition. A fix grown too old (no new
                        // ones: indoors, location switched off) turns to null, so the dot goes instead of staying.
                        value =
                            tracker.latest?.takeIf { System.currentTimeMillis() - it.timeMillis <= maxAgeMs }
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

/** The live page's receiver, kept for the process (stopped, never released, while the page is away). */
private object PhoneGps {
    @Volatile
    private var tracker: GpsTracker? = null
    fun get(context: Context): GpsTracker =
        tracker ?: synchronized(this) {
            tracker ?: GpsTracker(context.applicationContext).also { tracker = it }
        }
}
