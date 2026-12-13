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

/** Check that an offline first launch makes just one attempt and retries only on request. */
class GuestActivationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun automaticStartAndExplicitRetry() {
        var calls = 0
        fun label(id: Int) = rule.activity.getString(id)
        rule.setContent {
            ReferenceActivation {
                calls++
                if (calls == 1) ReferenceIssue.NETWORK else ReferenceIssue.SERVER
            }
        }
        rule.onNodeWithText(label(R.string.settings_reference_network)).assertIsDisplayed()
        rule.runOnIdle { assertEquals(1, calls) }
        rule.onNodeWithText(label(R.string.settings_reference_retry)).performClick()
        rule.onNodeWithText(label(R.string.settings_reference_server)).assertIsDisplayed()
        rule.runOnIdle { assertEquals(2, calls) }
    }
}
