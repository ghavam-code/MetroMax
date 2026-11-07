package ir.metroyab.notify

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Sets the loudness of the alarm stream (what the app's sounds and voices play on) to the app's own
 * percentage, whatever the phone's volume keys say, and puts the phone's level back afterwards.
 */
class AppVolume(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var saved: Int? = null
    private val restoreLater = Runnable { restore() }

    /** Loud as the app's [percent] asks; restored by [restore] (or by itself after [holdMs]). */
    fun apply(percent: Int, holdMs: Long = 0L) {
        val am = audio ?: return
        runCatching {
            if (saved == null) saved = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            // The stream goes to full: the loudness is then set by the player's own volume ([gain]), so the
            // phone's volume keys cannot change it.
            am.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
        }
        handler.removeCallbacks(restoreLater)
        if (holdMs > 0) handler.postDelayed(restoreLater, holdMs)
    }

    companion object {
        /** Player volume (0..1) for the app's percent: a squared curve, as loudness is felt. */
        fun gain(percent: Int): Float = (percent.coerceIn(10, 100) / 100f).let { it * it }
    }

    fun restore() {
        handler.removeCallbacks(restoreLater)
        val was = saved ?: return
        saved = null
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_ALARM, was, 0) }
    }
}
