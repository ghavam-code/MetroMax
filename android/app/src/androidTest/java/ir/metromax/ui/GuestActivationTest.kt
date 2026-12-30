package ir.metromax.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ir.metromax.R
import ir.metromax.online.ReferenceIssue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Exercise automatic network recovery and explicit retry for permanent errors. */
class GuestActivationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun reconnectOpensContentWithoutRestart() {
        var calls = 0
        val ready = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            if (ready.value) androidx.compose.material3.Text("Ready")
            else ReferenceActivation(connected = { true }) { progress ->
                calls++
                if (calls == 1) ReferenceIssue.NETWORK else {
                    progress(1f)
                    ready.value = true
                    null
                }
            }
        }
        rule.onNodeWithText(rule.activity.getString(R.string.settings_reference_network)).assertIsDisplayed()
        rule.mainClock.advanceTimeBy(1100)
        rule.onNodeWithText("Ready").assertIsDisplayed()
        rule.runOnIdle { assertEquals(2, calls) }
    }

    @Test fun automaticStartAndExplicitRetry() {
        var calls = 0
        fun label(id: Int) = rule.activity.getString(id)
        rule.setContent {
            ReferenceActivation {
                calls++
                if (calls == 1) ReferenceIssue.INVALID else ReferenceIssue.SERVER
            }
        }
        rule.onNodeWithText(label(R.string.settings_reference_invalid)).assertIsDisplayed()
        rule.runOnIdle { assertEquals(1, calls) }
        rule.onNodeWithText(label(R.string.settings_reference_retry)).performClick()
        rule.onNodeWithText(label(R.string.settings_reference_server)).assertIsDisplayed()
        rule.runOnIdle { assertEquals(2, calls) }
    }
}
