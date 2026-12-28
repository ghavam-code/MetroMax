package ir.metromax.monitoring

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.perf.FirebasePerformance
import com.google.firebase.perf.metrics.Trace
import ir.metromax.R
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.settings.Toggle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Explicit opt-in before SDK initialization. A telemetry failure must not break travel or account calls. */
internal object Monitor {
    private const val TAG = "MetroMonitor"
    private const val PREFS = "firebase_consent"
    private const val SHARE = "share"
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val active = MutableStateFlow(false)
    private val failed = MutableStateFlow(false)
    private lateinit var application: Application
    private lateinit var scope: CoroutineScope
    private var started = 0L
    private var firstFrame = true
    private var installed = false

    /** No ID or SDK registration is needed to read the local choice. */
    fun attach(app: Application, appScope: CoroutineScope) {
        application = app
        scope = appScope
        started = SystemClock.elapsedRealtime()
        scope.launch(worker) {
            if (application.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(SHARE, false)) {
                configure(true)
            }
        }
    }

    /** Serialize changes so an earlier activation cannot overtake withdrawal of consent. */
    private fun configure(enable: Boolean) {
        val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        try {
            failed.value = false
            if (!enable) {
                active.value = false
                check(prefs.edit().putBoolean(SHARE, false).commit())
            }
            if (!installed) {
                if (!enable) return
                val previous = checkNotNull(Thread.getDefaultUncaughtExceptionHandler())
                checkNotNull(FirebaseApp.initializeApp(application))
                FirebaseCrashlytics.getInstance()
                val handler = checkNotNull(Thread.getDefaultUncaughtExceptionHandler())
                check(handler !== previous)
                // Never pass a request body, exception message, causes or suppressed errors to the SDK.
                Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                    if (active.value) handler.uncaughtException(thread, ReportPrivacy.redact(error))
                    else previous.uncaughtException(thread, error)
                }
                installed = true
            }
            val crashes = FirebaseCrashlytics.getInstance()
            val performance = FirebasePerformance.getInstance()
            if (enable && !prefs.getBoolean(SHARE, false)) check(prefs.edit().putBoolean(SHARE, true).commit())
            crashes.setCrashlyticsCollectionEnabled(enable)
            performance.isPerformanceCollectionEnabled = enable
            if (!enable) crashes.deleteUnsentReports()
            active.value = enable
        } catch (e: RuntimeException) {
            failed.value = true
            Log.w(TAG, "Monitoring configuration failed: ${e.javaClass.simpleName}")
        }
    }

    @Composable
    fun Preferences() {
        val share by active.collectAsStateWithLifecycle()
        val error by failed.collectAsStateWithLifecycle()
        SectionCard(stringResource(R.string.monitor_title)) {
            Text(stringResource(R.string.monitor_hint))
            Toggle(R.string.monitor_enable, share) { value -> scope.launch(worker) { configure(value) } }
            if (error) Text(stringResource(R.string.monitor_error))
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
