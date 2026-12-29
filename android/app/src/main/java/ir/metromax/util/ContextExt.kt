package ir.metromax.util

import android.content.Context
import android.content.Intent

/**
 * Starts [intent] as a new task. A phone that has no screen for it (an unknown maker's settings page) does nothing
 * instead of crashing; every "open this system screen" in the app goes through here.
 */
fun Context.openSafely(intent: Intent) {
    tryOpen(intent)
}

/** Website links offer a copy fallback when Android cannot find a browser. */
internal fun Context.tryOpen(intent: Intent): Boolean {
    return runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
