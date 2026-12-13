package ir.metromax.ui.profile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.profile.LoginPreview
import ir.metromax.ui.theme.MetroTheme
import org.junit.Rule
import org.junit.Test

/** Check the profile entry and disclosure without sending any identity or SMS. */
class LoginScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun loginShowsThePurposeAndRejectsEmptyInputs() {
        val app = rule.activity.application
        val preview = LoginPreview()
        val open = mutableStateOf(false)
        rule.setContent {
            MetroTheme(ThemeMode.DARK) {
                androidx.compose.material3.Surface {
                    if (open.value) LoginScreen(preview) { open.value = false }
                    else LoginCard { open.value = true }
                }
            }
        }
        rule.onNodeWithText(app.getString(R.string.profile_login)).performClick()
        if (InstrumentationRegistry.getArguments().getString("captureLogin") == "true") {
            val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
            app.openFileOutput("login-preview.png", android.content.Context.MODE_PRIVATE).use {
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        rule.onNodeWithText(app.getString(R.string.profile_identity_reason)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(app.getString(R.string.profile_send_code)).performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.kyc1_invalid)).assertExists()
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextReplacement("09121111111")
        inputs[1].performTextReplacement("0013542419")
        rule.onNodeWithText(app.getString(R.string.profile_send_code)).performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.profile_login_confirm)).assertExists()
    }
}
