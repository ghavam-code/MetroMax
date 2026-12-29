package ir.metromax.monitoring

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.firebase.FirebaseApp
import ir.metromax.MetroApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** The server switch starts reporting; a missing project must leave travel usable. */
class ConsentTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun serverSwitchStartsReportingWithoutAUserToggle() {
        val app = ui.activity.application as MetroApp
        // This debug-only offline fixture cannot reach the settings service.
        val store = app.container.baseSettings
        assertFalse(store.settings.value.firebaseReports)
        assertTrue(FirebaseApp.getApps(app).isEmpty())
        val field = store.javaClass.getDeclaredField("_settings").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val settings = field.get(store) as kotlinx.coroutines.flow.MutableStateFlow<ir.metromax.online.BaseSettings>
        settings.value = ir.metromax.online.BaseSettings.parse("""[{"name":"firebase_reports","int_value":1}]""")
        if (com.google.firebase.FirebaseOptions.fromResource(app) != null) {
            ui.waitUntil(10000) { FirebaseApp.getApps(app).isNotEmpty() }
            assertEquals(1, FirebaseApp.getApps(app).size)
            ui.waitUntil(10000) { com.google.firebase.perf.FirebasePerformance.getInstance().isPerformanceCollectionEnabled }
            settings.value = ir.metromax.online.BaseSettings()
            ui.waitUntil(10000) { !com.google.firebase.perf.FirebasePerformance.getInstance().isPerformanceCollectionEnabled }
            assertEquals(7, runBlocking { Monitor.rpc { 7 } })
            settings.value = ir.metromax.online.BaseSettings.parse("""[{"name":"firebase_reports","int_value":1}]""")
            ui.waitUntil(10000) { com.google.firebase.perf.FirebasePerformance.getInstance().isPerformanceCollectionEnabled }
            assertEquals(1, FirebaseApp.getApps(app).size)
            return
        }
        val started = android.os.SystemClock.elapsedRealtime()
        ui.waitUntil(3000) { android.os.SystemClock.elapsedRealtime() - started >= 1500 }
        assertTrue(FirebaseApp.getApps(app).isEmpty())
        assertEquals(7, runBlocking { Monitor.rpc { 7 } })
    }
}
