package ir.metromax.notify

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * Sets the loudness of the alarm stream (what the app's sounds and voices play on) to the app's own
 * percentage, whatever the phone's volume keys say, and puts the phone's level back afterwards.
 *
 * Several players use the stream at once (the chime, the station voice, the alarm), so the phone's own
 * level is saved once, by the first of them, and put back only when the last one has let go. The saved
 * level is also written to disk: if the app dies while the stream is at full, the next start restores it
 * ([restoreLeftover]).
 */
class AppVolume(private val context: Context) {
    private val audio = ContextCompat.getSystemService(context, AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var holding = false
    private val restoreLater = Runnable { restore() }

    /** Loud as the app's [percent] asks; restored by [restore] (or by itself after [holdMs]). */
    fun apply(percent: Int, holdMs: Long = 0L) {
        val am = audio ?: return
        if (!holding) {
            holding = true
            synchronized(lock) {
                if (holders++ == 0) {
                    val current =
                        runCatching { am.getStreamVolume(AudioManager.STREAM_ALARM) }.getOrNull()
                    saved = current
                    if (current != null) prefs(context).edit().putInt(KEY_SAVED, current).apply()
                }
            }
        }
        // The stream goes to full: the loudness is then set by the player's own volume ([gain]), so the
        // phone's volume keys cannot change it.
        runCatching {
            am.setStreamVolume(
                AudioManager.STREAM_ALARM,
                am.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                0
            )
        }
        handler.removeCallbacks(restoreLater)
        if (holdMs > 0) handler.postDelayed(restoreLater, holdMs)
    }

    fun restore() {
        handler.removeCallbacks(restoreLater)
        if (!holding) return
        holding = false
        synchronized(lock) {
            if (--holders > 0) return
            holders = 0
            val was = saved ?: return
            saved = null
            runCatching { audio?.setStreamVolume(AudioManager.STREAM_ALARM, was, 0) }
            prefs(context).edit().remove(KEY_SAVED).apply()
        }
    }

    companion object {
        private const val PREFS = "app_volume"
        private const val KEY_SAVED = "saved_alarm_stream"
        private val lock = Any()
        private var holders = 0
        private var saved: Int? = null

        private fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        /** Player volume (0..1) for the app's percent: a squared curve, as loudness is felt. */
        fun gain(percent: Int): Float = (percent.coerceIn(10, 100) / 100f).let { it * it }

        /** At app start: a level saved by a run that died before putting it back is restored now. */
        fun restoreLeftover(context: Context) {
            val p = prefs(context)
            val was = p.getInt(KEY_SAVED, -1).takeIf { it >= 0 } ?: return
            synchronized(lock) {
                if (holders == 0) {
                    runCatching {
                        ContextCompat.getSystemService(context, AudioManager::class.java)
                            ?.setStreamVolume(AudioManager.STREAM_ALARM, was, 0)
                    }
                    p.edit().remove(KEY_SAVED).apply()
                }
            }
        }
    }
}
