package ir.metromax.notify

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat

object Haptics {
    val SHORT = longArrayOf(0, 120, 80, 120)
    val PRE_ALARM = longArrayOf(0, 400, 200, 400, 200, 400)
    val ALARM = longArrayOf(0, 800, 400, 800, 400)

    /**
     * The vibrator that started the repeating alarm. Honor's cancel only stops a waveform started
     * on that same instance; a fresh locale Context is a different instance and leaves the alarm running.
     */
    @Volatile
    private var repeating: Vibrator? = null

    fun vibrator(context: Context): Vibrator? {
        val app = host(context)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.getSystemService(app, VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ContextCompat.getSystemService(app, Vibrator::class.java)
        }
    }

    /** @param repeatFrom index to loop from, or -1 to play once. */
    fun vibrate(
        context: Context,
        pattern: LongArray,
        repeatFrom: Int = -1,
        alarm: Boolean = false
    ) {
        val vibrator = vibrator(context)?.takeIf { it.hasVibrator() } ?: return
        val effect = VibrationEffect.createWaveform(pattern, repeatFrom)
        if (alarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(
                effect,
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
            )
        } else {
            vibrator.vibrate(effect)
        }
        if (repeatFrom >= 0) repeating = vibrator
    }

    /** Stops this app's alarm waveform. Safe to call more than once. */
    fun cancel(context: Context) {
        val held = repeating
        repeating = null
        runCatching { held?.cancel() }
        runCatching { vibrator(context)?.cancel() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                ContextCompat.getSystemService(host(context), VibratorManager::class.java)?.cancel()
            }
        }
    }

    private fun host(context: Context): Context = context.applicationContext ?: context
}
