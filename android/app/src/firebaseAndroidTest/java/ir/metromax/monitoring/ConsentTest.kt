package ir.metromax.monitoring

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.firebase.FirebaseApp
import ir.metromax.R
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Only in the unconfigured check build. A missing project must leave travel usable. */
class ConsentTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun noAutomaticInitializationOrImplicitConsent() {
        val app = ui.activity.application
        check(FirebaseApp.getApps(app).isEmpty())
        ui.setContent { Monitor.Preferences() }
        val toggle = ui.onNode(isToggleable())
        toggle.assertIsOff().performClick()
        if (com.google.firebase.FirebaseOptions.fromResource(app) != null) {
            ui.waitUntil(10000) { ui.onAllNodes(isOn()).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(1, FirebaseApp.getApps(app).size)
            assertEquals(7, runBlocking { Monitor.rpc { 7 } })
            toggle.performClick()
            ui.waitUntil(10000) { ui.onAllNodes(isOff()).fetchSemanticsNodes().isNotEmpty() }
            ui.waitUntil(10000) {
                !com.google.firebase.perf.FirebasePerformance.getInstance().isPerformanceCollectionEnabled
            }
            return
        }
        val message = ui.activity.getString(R.string.monitor_error)
        ui.waitUntil(10000) { ui.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty() }
        toggle.assertIsOff()
        assertTrue(FirebaseApp.getApps(app).isEmpty())
        assertEquals(7, runBlocking { Monitor.rpc { 7 } })
    }
}
