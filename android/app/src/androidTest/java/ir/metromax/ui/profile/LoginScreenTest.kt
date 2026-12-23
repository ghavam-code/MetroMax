package ir.metromax.ui.profile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.model.AppLanguage
import ir.metromax.online.LoginAction
import ir.metromax.online.LoginReply
import ir.metromax.online.LoginRequest
import ir.metromax.ui.theme.MetroTheme
import org.junit.Rule
import org.junit.Test

/** Check the current account screens without sending identity, SMS or a real password. */
class LoginScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun loginPasswordHidesOnPauseAndReentry() {
        val app = rule.activity.application
        val show = app.getString(R.string.profile_show_password)
        val hide = app.getString(R.string.profile_hide_password)
        setSignIn { LoginReply.OK }
        rule.onNodeWithText(app.getString(R.string.profile_enter)).performClick()
        val password = rule.onAllNodes(hasSetTextAction())[1]
        password.performTextReplacement(TEST_PASSWORD)
        // KeyboardType.Password keeps the Password semantics even while the eye reveals the text.
        rule.onNodeWithContentDescription(show).assertExists()
        rule.onNodeWithContentDescription(show).performClick()
        rule.onNodeWithContentDescription(hide).assertExists()
        password.assertTextContains(TEST_PASSWORD)
        rule.onNodeWithContentDescription(hide).performClick()
        rule.onNodeWithContentDescription(show).assertExists()
        rule.onNodeWithContentDescription(show).performClick()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.onNodeWithContentDescription(show).assertExists()
        rule.onNodeWithContentDescription(show).performClick()
        password.assertTextContains(TEST_PASSWORD)
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText(app.getString(R.string.profile_enter)).performClick()
        rule.onNodeWithContentDescription(show).assertExists()
    }

    @Test fun passwordEyesAreIndependent() {
        val app = rule.activity.application
        val show = app.getString(R.string.profile_show_password)
        val hide = app.getString(R.string.profile_hide_password)
        rule.setContent {
            MetroTheme(ThemeMode.DARK) {
                val scope = rememberCoroutineScope()
                val flow = remember { AccountFlow(scope) }
                AccountSecurity(flow, submit = { LoginReply.OK })
            }
        }
        rule.onNodeWithText(app.getString(R.string.profile_set)).performClick()
        val fields = rule.onAllNodes(hasSetTextAction())
        val eyes = rule.onAllNodesWithContentDescription(show)
        eyes.assertCountEquals(3)
        fields[1].performTextReplacement(TEST_PASSWORD)
        eyes[1].performClick()
        fields[1].assertTextContains(TEST_PASSWORD)
        rule.onAllNodesWithContentDescription(show).assertCountEquals(2)
        rule.onNodeWithContentDescription(hide).assertExists()
        rule.onNodeWithContentDescription(hide).performClick()
        rule.onAllNodesWithContentDescription(show).assertCountEquals(3)
    }

    @Test fun loginShowsThePurposeAndRejectsEmptyInputs() {
        val app = rule.activity.application
        val calls = mutableListOf<LoginAction>()
        setSignIn { request ->
            calls.add(request.action)
            request.ttl = 300
            request.resend = 60
            LoginReply.OK
        }
        rule.onNodeWithText(app.getString(R.string.profile_register)).assertExists()
        rule.onNodeWithText(app.getString(R.string.profile_register)).performClick()
        rule.onNodeWithText(app.getString(R.string.profile_identity_reason)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(app.getString(R.string.profile_send_code)).performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.kyc1_invalid)).assertExists()
        rule.runOnIdle { check(calls.isEmpty()) }
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextReplacement(TEST_NATIONAL)
        inputs[1].performTextReplacement(TEST_MOBILE)
        rule.onNodeWithText(app.getString(R.string.profile_send_code)).performScrollTo().performClick()
        rule.waitUntil(5_000) { calls == listOf(LoginAction.SEND) }
        rule.onAllNodes(hasSetTextAction())[0].performTextReplacement(TEST_CODE)
        rule.onNodeWithText(app.getString(R.string.profile_login_confirm)).performScrollTo().performClick()
        rule.waitUntil(5_000) { calls == listOf(LoginAction.SEND, LoginAction.VERIFY) }
    }

    @Test fun matchingAccountNeedsPasswordAndNoCode() {
        val app = rule.activity.application
        val calls = mutableListOf<LoginAction>()
        setSignIn { request ->
            calls.add(request.action)
            LoginReply.MATCH
        }
        rule.onNodeWithText(app.getString(R.string.profile_register)).performClick()
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextReplacement(TEST_NATIONAL)
        inputs[1].performTextReplacement(TEST_MOBILE)
        rule.onNodeWithText(app.getString(R.string.profile_send_code)).performScrollTo().performClick()
        rule.waitUntil(5_000) { calls == listOf(LoginAction.SEND) }
        rule.onNodeWithText(app.getString(R.string.profile_password)).assertExists()
        rule.onNodeWithText(app.getString(R.string.profile_code)).assertDoesNotExist()
    }

    @Test fun otpIsSentOnlyAfterTheUserAsksAndNotTwiceWhileBusy() {
        val app = rule.activity.application
        val calls = mutableListOf<LoginAction>()
        setSignIn { request ->
            calls.add(request.action)
            request.ttl = 300
            request.resend = 60
            LoginReply.OK
        }
        rule.onNodeWithText(app.getString(R.string.profile_register)).performClick()
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextReplacement(TEST_NATIONAL)
        inputs[1].performTextReplacement(TEST_MOBILE)
        rule.runOnIdle { check(calls.isEmpty()) }
        rule.onNodeWithText(app.getString(R.string.profile_send_code)).performScrollTo().performClick()
        rule.waitUntil(5_000) { calls.size == 1 }
        // A successful send leaves the identity form, so a second tap cannot send another code.
        rule.onNodeWithText(app.getString(R.string.profile_send_code)).assertDoesNotExist()
        rule.runOnIdle { check(calls == listOf(LoginAction.SEND)) }
    }

    @Test fun passwordLoginSendsOnlyThePasswordAction() {
        val app = rule.activity.application
        val calls = mutableListOf<LoginRequest>()
        setSignIn { request ->
            calls.add(request)
            LoginReply.OK
        }
        rule.onNodeWithText(app.getString(R.string.profile_enter)).performClick()
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextReplacement(TEST_MOBILE)
        inputs[1].performTextReplacement(TEST_PASSWORD)
        rule.onNodeWithText(app.getString(R.string.profile_enter)).performScrollTo().performClick()
        rule.waitUntil(5_000) { calls.singleOrNull()?.action == LoginAction.PASSWORD }
    }

    @Test fun recoverOpensTheSmsPath() {
        val app = rule.activity.application
        setSignIn { LoginReply.OK }
        rule.onNodeWithText(app.getString(R.string.profile_enter)).performClick()
        rule.onNodeWithText(app.getString(R.string.profile_reset)).performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.profile_recover_note)).assertExists()
        rule.onNodeWithText(app.getString(R.string.profile_send_code)).assertExists()
    }

    @Test fun passwordAndLogoutNeedExplicitActions() {
        val app = rule.activity.application
        val calls = mutableListOf<LoginAction>()
        rule.setContent {
            MetroTheme(ThemeMode.DARK) {
                val scope = rememberCoroutineScope()
                val flow = remember { AccountFlow(scope) }
                AccountSecurity(flow, submit = {
                    calls.add(it.action)
                    LoginReply.OK
                })
            }
        }
        rule.onNodeWithText(app.getString(R.string.profile_set)).performClick()
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement(TEST_PASSWORD)
        fields[1].performTextReplacement(TEST_PASSWORD)
        fields[2].performTextReplacement(TEST_PASSWORD)
        rule.onNode(hasText(app.getString(R.string.profile_set)) and hasClickAction()).performClick()
        rule.waitUntil(5_000) { calls == listOf(LoginAction.CHANGE) }
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText(app.getString(R.string.profile_device)).performClick()
        val logout = rule.onNodeWithText(app.getString(R.string.profile_sign_out))
        logout.performClick()
        rule.runOnIdle { check(calls == listOf(LoginAction.CHANGE)) }
        logout.performClick()
        rule.waitUntil(5_000) { calls.last() == LoginAction.LOGOUT }
    }

    @Test fun englishAccountChoiceUsesEnglishLabels() {
        val app = rule.activity
        val english = app.createConfigurationContext(
            android.content.res.Configuration(app.resources.configuration).apply {
                setLocale(java.util.Locale.ENGLISH)
            }
        )
        rule.setContent {
            CompositionLocalProvider(LocalContext provides english) {
                MetroTheme(ThemeMode.LIGHT, AppLanguage.ENGLISH) {
                    val scope = rememberCoroutineScope()
                    val flow = remember { AccountFlow(scope) }
                    PassengerSignIn(flow, submit = { LoginReply.OK })
                }
            }
        }
        rule.onNodeWithText(english.getString(R.string.profile_enter)).assertExists()
        rule.onNodeWithText(english.getString(R.string.profile_register)).assertExists()
    }

    private fun setSignIn(submit: Submit) {
        rule.setContent {
            MetroTheme(ThemeMode.LIGHT) {
                val scope = rememberCoroutineScope()
                val flow = remember { AccountFlow(scope) }
                PassengerSignIn(flow, submit)
            }
        }
    }

    private companion object {
        const val TEST_PASSWORD = "example-test-pass"
        const val TEST_MOBILE = "09121111111"
        const val TEST_NATIONAL = "0013542419"
        const val TEST_CODE = "123456"
    }
}
