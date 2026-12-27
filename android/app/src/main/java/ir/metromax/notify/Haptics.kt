package ir.metromax.notify

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat

/**
 * Shared vibrator control. A repeating waveform has one owner so a settings preview cannot
 * cancel the trip alarm, and an old preview callback cannot stop a newer alarm.
 */
object Haptics {
    val SHORT = longArrayOf(0, 120, 80, 120)
    val PRE_ALARM = longArrayOf(0, 400, 200, 400, 200, 400)
    val ALARM = longArrayOf(0, 800, 400, 800, 400)

    enum class Owner { NONE, PREVIEW, ALARM }

    /**
     * The vibrator that started the repeating alarm. Honor's cancel only stops a waveform started
     * on that same instance; a fresh locale Context is a different instance and leaves the alarm running.
     */
    @Volatile
    private var repeating: Vibrator? = null

    @Volatile
    private var owner: Owner = Owner.NONE

    @Volatile
    private var session: Int = 0

    fun vibrator(context: Context): Vibrator? {
        val app = host(context)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.getSystemService(app, VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ContextCompat.getSystemService(app, Vibrator::class.java)
        }
    }

    fun currentOwner(): Owner = owner

    fun currentSession(): Int = session

    /** @param repeatFrom index to loop from, or -1 to play once. */
    fun vibrate(
        context: Context,
        pattern: LongArray,
        repeatFrom: Int = -1,
        alarm: Boolean = false,
        owner: Owner = if (repeatFrom >= 0) Owner.ALARM else Owner.NONE,
    ) {
        if (repeatFrom >= 0 && owner == Owner.PREVIEW && this.owner == Owner.ALARM) return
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
        if (repeatFrom >= 0) {
            repeating = vibrator
            this.owner = owner
            session++
        }
    }

    /**
     * Stops this app's alarm waveform. When [owner] is set, a preview can only cancel its own
     * waveform and cannot touch a live trip alarm. Safe to call more than once.
     */
    fun cancel(context: Context, owner: Owner? = null) {
        if (owner != null && this.owner != Owner.NONE && this.owner != owner) return
        val held = repeating
        repeating = null
        this.owner = Owner.NONE
        session++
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
