package ir.metromax

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicit emulator-only smoke test. Never packaged in the app, even in Debug. */
class FirebaseProbeTest {
    @Test fun synthetic() {
        val phase = InstrumentationRegistry.getArguments().getString("metroFirebaseProbe")
        assumeTrue(phase in setOf("trace", "fatal") && android.os.Build.MODEL.contains("sdk"))
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MetroApp
        check(BuildConfig.DEBUG)
        runBlocking {
            withTimeout(60_000L) { app.container.baseSettings.settings.first { it.firebaseReports } }
            withTimeout(15_000L) {
                val monitor = Class.forName("ir.metromax.monitoring.Monitor")
                val active = monitor.getDeclaredField("active").apply { isAccessible = true }
                (active.get(null) as kotlinx.coroutines.flow.StateFlow<*>).first { it == true }
            }
        }
        // Keep the test compilable without Firebase. Only exercise the real SDK on the enabled APK.
        val type = Class.forName("com.google.firebase.crashlytics.FirebaseCrashlytics")
        val sdk = type.getMethod("getInstance").invoke(null)
        if (phase == "fatal") {
            val thread = Thread.currentThread()
            checkNotNull(Thread.getDefaultUncaughtExceptionHandler()).uncaughtException(
                thread, IllegalStateException("SYNTHETIC_${BuildConfig.VERSION_CODE}_PRIVATE_MARKER")
            )
            error("Handler returned")
        }
        type.getMethod("recordException", Throwable::class.java).invoke(sdk, IllegalStateException("QA${BuildConfig.VERSION_CODE}"))
        val perf = Class.forName("com.google.firebase.perf.FirebasePerformance")
        val trace = perf.getMethod("newTrace", String::class.java)
            .invoke(perf.getMethod("getInstance").invoke(null), "metro_qa_${BuildConfig.VERSION_CODE}")
        trace.javaClass.getMethod("start").invoke(trace)
        try {
            Thread.sleep(100)
        } finally {
            trace.javaClass.getMethod("stop").invoke(trace)
        }
    }
}
