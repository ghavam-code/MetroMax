package ir.metromax.ui.profile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.online.LoginReply
import ir.metromax.online.LoginAction
import ir.metromax.ui.theme.MetroTheme
import org.junit.Rule
import org.junit.Test

/** Check the profile entry and disclosure without sending any identity or SMS. */
class LoginScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** Exercise the real entry form without sending credentials to the server. */
    @Test fun loginPasswordHidesOnPauseAndReentry() {
        val app = rule.activity.application
        val show = app.getString(R.string.profile_show_password)
        val hide = app.getString(R.string.profile_hide_password)
        val masked = SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)
        rule.setContent {
            MetroTheme(ThemeMode.LIGHT) { PassengerSignIn { error("Unexpected submission") } }
        }
        fun enter() = rule.onNodeWithText(app.getString(R.string.profile_enter)).performScrollTo().performClick()
        enter()
        val password = rule.onAllNodes(hasSetTextAction())[1]
        password.performTextReplacement(TEST_PASSWORD)
        password.assert(masked)
        rule.onNodeWithContentDescription(show).performScrollTo().performClick()
        password.assert(!masked).assertTextContains(TEST_PASSWORD)
        rule.onNodeWithContentDescription(hide).performClick()
        password.assert(masked)
        rule.onNodeWithContentDescription(show).performClick()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        password.assert(masked)
        rule.onNodeWithContentDescription(show).performScrollTo().performClick()
        password.assertTextContains(TEST_PASSWORD)
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        enter()
        password.assert(masked)
    }

    /** The current, new and repeated passwords must not share visibility across fields or modes. */
    @Test fun passwordDialogEyesAreIndependent() {
        val app = rule.activity.application
        val show = app.getString(R.string.profile_show_password)
        val hide = app.getString(R.string.profile_hide_password)
        val masked = SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)
        rule.setContent {
            MetroTheme(ThemeMode.DARK) { PasswordDialog({ error("Unexpected submission") }) {} }
        }
        val fields = rule.onAllNodes(hasSetTextAction())
        val eyes = rule.onAllNodesWithContentDescription(show)
        eyes.assertCountEquals(3)
        for (index in 2..4) {
            fields[index].performScrollTo().performTextReplacement(TEST_PASSWORD)
            eyes[index - 2].performScrollTo().performClick()
            fields[index].assert(!masked).assertTextContains(TEST_PASSWORD)
            rule.onAllNodes(masked).assertCountEquals(2)
            rule.onNodeWithContentDescription(hide).performClick()
        }
        eyes[1].performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.profile_first_password)).performScrollTo().performClick()
        eyes.assertCountEquals(2)
        rule.onAllNodes(masked).assertCountEquals(2)
        fields[1].performTextReplacement(TEST_PASSWORD)
        eyes[1].performScrollTo().performClick()
        fields[1].assert(!masked).assertTextContains(TEST_PASSWORD)
        fields[0].assert(masked)
    }

    private companion object {
        const val TEST_PASSWORD = "example-test-pass"
    }

    @Test fun loginShowsThePurposeAndRejectsEmptyInputs() {
        val app = rule.activity.application
        var verified = false
        rule.setContent {
            MetroTheme(ThemeMode.DARK) {
                androidx.compose.material3.Surface {
                    PassengerSignIn {
                        if (it.action == LoginAction.VERIFY) verified = it.secret == "123456"
                        LoginReply.OK
                    }
                }
            }
        }
        rule.onNodeWithText(app.getString(R.string.profile_register)).assertExists()
        if (InstrumentationRegistry.getArguments().getString("captureLogin") == "true") {
            val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
            app.openFileOutput("login-preview.png", android.content.Context.MODE_PRIVATE).use {
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        rule.onNodeWithText(app.getString(R.string.profile_register)).performClick()
        rule.onNodeWithText(app.getString(R.string.profile_identity_reason)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(app.getString(R.string.profile_next)).performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.kyc1_invalid)).assertExists()
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextReplacement("09121111111")
        inputs[1].performTextReplacement("0013542419")
        rule.onNodeWithText(app.getString(R.string.profile_next)).performScrollTo().performClick()
        inputs[0].performTextReplacement("۱۲۳۴۵۶")
        rule.onNodeWithText(app.getString(R.string.profile_login_confirm)).performScrollTo().performClick()
        rule.runOnIdle { check(verified) }
    }

    @Test fun matchingAccountNeedsPasswordAndNoCode() {
        val app = rule.activity.application
        val actions = mutableListOf<LoginAction>()
        rule.setContent {
            MetroTheme(ThemeMode.LIGHT) {
                PassengerSignIn { actions.add(it.action); LoginReply.MATCH }
            }
        }
        rule.onNodeWithText(app.getString(R.string.profile_register)).performClick()
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextReplacement("09121111111")
        inputs[1].performTextReplacement("0013542419")
        rule.onNodeWithText(app.getString(R.string.profile_next)).performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.profile_password)).assertExists()
        rule.onNodeWithText(app.getString(R.string.profile_code)).assertDoesNotExist()
        check(actions == listOf(LoginAction.SEND))
    }

    @Test fun passwordAndLogoutNeedExplicitActions() {
        val app = rule.activity.application
        val actions = mutableListOf<LoginAction>()
        rule.setContent {
            MetroTheme(ThemeMode.DARK) {
                androidx.compose.material3.Surface {
                    AccountActions { actions.add(it.action); LoginReply.OK }
                }
            }
        }
        val fields = rule.onAllNodes(hasSetTextAction())
        for (i in 0..1) fields[i].performTextReplacement("example-test-pass")
        rule.onNode(hasText(app.getString(R.string.profile_set)) and hasClickAction()).performClick()
        val logout = rule.onNodeWithText(app.getString(R.string.profile_sign_out))
        logout.performClick()
        rule.runOnIdle { check(actions == listOf(LoginAction.SET)) }
        logout.performClick()
        rule.runOnIdle { check(actions.last() == LoginAction.LOGOUT) }
    }
}
