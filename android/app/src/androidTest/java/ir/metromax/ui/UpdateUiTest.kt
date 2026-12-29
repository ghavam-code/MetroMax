package ir.metromax.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.model.AppLanguage
import ir.metromax.ui.about.AboutContent
import ir.metromax.ui.theme.MetroTheme
import java.util.Locale
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Only render the named fixture, never capture the user's running application. */
class UpdateUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun preview() {
        val args = InstrumentationRegistry.getArguments()
        val page = args.getString("updatePage")
        assumeTrue(page in listOf("required", "optional", "about") && android.os.Build.MODEL.contains("sdk"))
        val language = if (args.getString("language") == "en") AppLanguage.ENGLISH else AppLanguage.PERSIAN
        val activity = rule.activity
        rule.setContent {
            val localized = remember {
                val config = Configuration(activity.resources.configuration)
                config.setLocale(Locale.forLanguageTag(language.tag))
                activity.createConfigurationContext(config)
            }
            CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides localized.resources.configuration) {
                MetroTheme(language = language) {
                    when (page) {
                        "required" -> ExpiredScreen(outdated = true, minimum = "1.1.164")
                        "optional" -> UpdateSuggestion {}
                        else -> AboutContent(true) {}
                    }
                }
            }
        }
        rule.waitForIdle()
        if (page != "optional") rule.onNodeWithText("metromaxiran.ir", substring = true).assertExists()
        val node = if (page == "optional") rule.onNode(isDialog()) else rule.onRoot()
        val image = node.captureToImage().asAndroidBitmap()
        activity.openFileOutput("update-preview.png", 0).use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
