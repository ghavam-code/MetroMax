package ir.metromax.tracking

import android.content.Context
import android.os.PowerManager
import androidx.core.content.ContextCompat

/**
 * The partial wake lock a tracking run holds: without it the CPU sleeps with the screen off and the scans stop in the
 * pocket. It times out by itself after [MAX_HOLD_MS] so a forgotten run cannot drain the battery for ever.
 */
class TrackingWakeLock(private val context: Context) {
    private var lock: PowerManager.WakeLock? = null

    fun acquire() {
        if (lock?.isHeld == true) return
        lock = ContextCompat.getSystemService(context, PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG)
            ?.apply { acquire(MAX_HOLD_MS) }
    }

    fun release() {
        lock?.takeIf { it.isHeld }?.release()
        lock = null
    }

    private companion object {
        const val TAG = "metromax:tracking"
        const val MAX_HOLD_MS = 4 * 60 * 60 * 1000L
    }
}
