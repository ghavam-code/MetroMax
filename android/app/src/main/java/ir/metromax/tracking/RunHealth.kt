package ir.metromax.tracking

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/** Keep only the latest local diagnostic, without positions, accounts or ride identifiers. */
internal object RunHealth {
    const val CHECK = "ir.metromax.CHECK"
    const val CANCEL = "ir.metromax.CANCEL_CHECK"
    const val PERIOD = 5000L
    const val LENGTH = 60000L
    const val LAB_LENGTH = 115 * 60000L
    private const val SAVE_INTERVAL = 30000L
    private const val TAG = "RunHealth"
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    val state = MutableStateFlow(Result())
    private var timing: RunTiming? = null
    private var saved = 0L

    /** An unfinished record after process recreation indicates interruption, not its cause. */
    data class Result(val status: String = "", val seconds: Long = 0, val gap: Long = 0,
        val check: Boolean = false, val dark: Long = 0)

    val confirmed = MutableStateFlow(false)

    /** Remember manual review separately from measured service continuity. */
    fun confirm(context: Context) {
        val app = context.applicationContext
        io.launch {
            app.getSharedPreferences(TAG, Context.MODE_PRIVATE).edit { putBoolean("manual", true) }
            confirmed.value = true
        }
    }

    /** Reconcile an unfinished local session with the OS exit record when available. */
    fun restore(context: Context) {
        val app = context.applicationContext
        io.launch {
            val p = app.getSharedPreferences(TAG, Context.MODE_PRIVATE)
            confirmed.value = p.getBoolean("manual", false)
            val status = p.getString("status", "").orEmpty()
            if (status == "running" && state.value == Result() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val exit = app.getSystemService(android.app.ActivityManager::class.java)
                        ?.getHistoricalProcessExitReasons(null, 0, 1)?.firstOrNull()
                    if (exit != null && exit.timestamp >= p.getLong("written", Long.MAX_VALUE) &&
                        exit.pid == p.getInt("pid", -1)) Log.i(TAG, "exitReason=${exit.reason}")
                } catch (e: RuntimeException) {
                    Log.w(TAG, "exit history unavailable", e)
                }
            }
            state.compareAndSet(Result(), Result(if (status == "running") "interrupted" else status,
                p.getLong("seconds", 0), p.getLong("gap", 0), p.getBoolean("check", false), p.getLong("dark", 0)))
        }
    }

    /** Mark a session before the first scan so an early process death leaves evidence. */
    fun start(context: Context, check: Boolean) {
        saved = SystemClock.elapsedRealtime()
        timing = RunTiming(saved)
        state.value = Result("running", check = check)
        save(context)
    }

    /** Count observed screen-off samples, not time inferred across a suspension. */
    fun beat(context: Context, expected: Long) {
        val clock = timing ?: return
        val now = SystemClock.elapsedRealtime()
        clock.sample(now, expected)
        val dark = context.getSystemService(android.os.PowerManager::class.java)?.isInteractive == false
        state.value = state.value.copy(seconds = clock.duration(now) / 1000, gap = clock.longest,
            dark = state.value.dark + if (dark) 1 else 0)
        if (now - saved >= SAVE_INTERVAL) {
            saved = now
            save(context)
        }
    }

    fun finish(context: Context, complete: Boolean) {
        val clock = timing ?: return
        timing = null
        state.value = state.value.copy(status = when {
            !complete || clock.samples == 0 -> "interrupted"
            clock.delayed -> "gap"
            else -> "ok"
        })
        save(context)
    }

    /** Serialize writes off the UI thread; debug output is an aggregate for device checks. */
    @Suppress("UseKtx") // Keep the commit result so a failed diagnostic write is visible.
    private fun save(context: Context) {
        val result = state.value
        val app = context.applicationContext
        io.launch {
            if (!app.getSharedPreferences(TAG, Context.MODE_PRIVATE).edit()
                .putLong("written", System.currentTimeMillis()).putInt("pid", android.os.Process.myPid())
                .putString("status", result.status).putLong("seconds", result.seconds)
                .putLong("gap", result.gap).putBoolean("check", result.check)
                .putLong("dark", result.dark).commit()) Log.w(TAG, "save failed")
            Log.i(TAG, "brand=${Build.MANUFACTURER} model=${Build.MODEL} api=${Build.VERSION.SDK_INT} $result")
        }
    }
}
