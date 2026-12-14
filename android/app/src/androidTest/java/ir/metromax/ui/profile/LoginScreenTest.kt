package ir.metromax.ui.profile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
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
