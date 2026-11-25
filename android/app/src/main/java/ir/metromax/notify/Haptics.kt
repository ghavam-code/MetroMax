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

    fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.getSystemService(context, VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ContextCompat.getSystemService(context, Vibrator::class.java)
        }

    /** @param repeatFrom index to loop from, or -1 to play once. */
    fun vibrate(context: Context, pattern: LongArray, repeatFrom: Int = -1, alarm: Boolean = false) {
        val vibrator = vibrator(context)?.takeIf { it.hasVibrator() } ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            vibrator.vibrate(pattern, repeatFrom)
            return
        }
        val effect = VibrationEffect.createWaveform(pattern, repeatFrom)
        if (alarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            vibrator.vibrate(effect)
        }
    }

    fun cancel(context: Context) = vibrator(context)?.cancel()
}
