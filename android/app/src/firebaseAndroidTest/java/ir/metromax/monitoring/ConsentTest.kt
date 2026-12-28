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
        assertTrue(app.container.baseSettings.settings.value.firebaseReports)
        if (com.google.firebase.FirebaseOptions.fromResource(app) != null) {
            ui.waitUntil(10000) { FirebaseApp.getApps(app).isNotEmpty() }
            assertEquals(1, FirebaseApp.getApps(app).size)
            assertEquals(7, runBlocking { Monitor.rpc { 7 } })
            return
        }
        val started = android.os.SystemClock.elapsedRealtime()
        ui.waitUntil(3000) { android.os.SystemClock.elapsedRealtime() - started >= 1500 }
        assertTrue(FirebaseApp.getApps(app).isEmpty())
        assertEquals(7, runBlocking { Monitor.rpc { 7 } })
    }
}
