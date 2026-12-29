package ir.metromax.monitoring

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.perf.FirebasePerformance
import com.google.firebase.perf.metrics.Trace
import ir.metromax.online.BaseSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Follows the server switch firebase_reports. A telemetry failure must not break travel or account calls. */
internal object Monitor {
    private const val TAG = "MetroMonitor"
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val active = MutableStateFlow(false)
    private lateinit var application: Application
    private lateinit var scope: CoroutineScope
    private var started = 0L
    private var firstFrame = true
    private var installed = false
    private var watching = false

    /** Starts from the last saved server copy, then follows later refreshes. */
    fun attach(app: Application, appScope: CoroutineScope, settings: StateFlow<BaseSettings>) {
        application = app
        scope = appScope
        started = SystemClock.elapsedRealtime()
        if (watching) return
        watching = true
        scope.launch(worker) {
            settings.map { it.firebaseReports }.distinctUntilChanged().collect { configure(it) }
        }
    }

    /** Serialize changes so an earlier activation cannot overtake a later off switch. */
    private fun configure(enable: Boolean) {
        try {
            if (!enable) active.value = false
            if (!installed) {
                if (!enable) return
                val previous = checkNotNull(Thread.getDefaultUncaughtExceptionHandler())
                val relay = CrashRelay(previous)
                Thread.setDefaultUncaughtExceptionHandler(relay)
                val handler = try {
                    checkNotNull(FirebaseApp.initializeApp(application))
                    FirebaseCrashlytics.getInstance()
                    checkNotNull(Thread.getDefaultUncaughtExceptionHandler()).also {
                        check(it !== relay && it !== previous)
                    }
                } catch (failure: Throwable) {
                    Thread.setDefaultUncaughtExceptionHandler(previous)
                    throw failure
                }
                // Never pass a request body, exception message, causes or suppressed errors to the SDK.
                Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                    if (active.value) relay.report(thread, error, handler)
                    else previous.uncaughtException(thread, error)
                }
                installed = true
            }
            val crashes = FirebaseCrashlytics.getInstance()
            val performance = FirebasePerformance.getInstance()
            // Automatic permission persists across processes. Authorize only the current pending batch.
            crashes.setCrashlyticsCollectionEnabled(false)
            performance.isPerformanceCollectionEnabled = enable
            if (enable) crashes.sendUnsentReports() else crashes.deleteUnsentReports()
            active.value = enable
        } catch (e: RuntimeException) {
            Log.w(TAG, "Monitoring configuration failed: ${e.javaClass.simpleName}")
        }
    }

    /** From section composition to the next frame, with a separate cold-process elapsed metric. */
    @Composable
    fun Screen(key: String) {
        LaunchedEffect(key) {
            val first = firstFrame
            firstFrame = false
            val trace = start(ReportPrivacy.section(key)) ?: return@LaunchedEffect
            try {
                withFrameNanos { }
                if (first) trace.putMetric("process_to_shell_ms", SystemClock.elapsedRealtime() - started)
            } catch (e: RuntimeException) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "Frame metric unavailable")
            } finally {
                finish(trace)
            }
        }
    }

    /** Only an aggregate duration. No host, route, RPC name, arguments, status text or response. */
    suspend fun <T> rpc(block: suspend () -> T): T {
        val trace = start("metro_rpc") ?: return block()
        return try { block() } finally { finish(trace) }
    }

    private fun start(name: String): Trace? {
        if (!active.value) return null
        return try {
            FirebasePerformance.getInstance().newTrace(name).also { it.start() }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Trace unavailable")
            null
        }
    }

    private fun finish(trace: Trace) {
        try {
            trace.stop()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Trace unavailable")
        }
    }
}
