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
        val version = ir.metromax.BuildConfig.VERSION_NAME
        val code = requireNotNull(ir.metromax.online.VersionReminder.code(version))
        val next = (code.toInt() + 1).toString().padStart(code.length, '0')
        val threshold = if (page == "required") next else code
        val policy = ir.metromax.online.BaseSettings.parse(
            """[{"name":"min_version_Mandatory","text_value":"$threshold"},
                {"name":"min_version_Optional","text_value":"$next"}]"""
        )
        val mandatory = policy.updateRequired(version)
        val suggest = ir.metromax.online.VersionReminder.below(version, policy.minimumRunnableVersion)
        rule.setContent {
            val localized = remember {
                val config = Configuration(activity.resources.configuration)
                config.setLocale(Locale.forLanguageTag(language.tag))
                activity.createConfigurationContext(config)
            }
            CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides localized.resources.configuration) {
                MetroTheme(language = language) {
                    when {
                        page == "about" -> AboutContent(true) {}
                        mandatory -> ExpiredScreen(outdated = true, minimum = policy.mandatoryVersion)
                        suggest -> UpdateSuggestion {}
                    }
                }
            }
        }
        rule.waitForIdle()
        val adminUpdate = ir.metromax.BuildConfig.ADMIN_EDITION && page != "about"
        val download = rule.onNodeWithText(activity.getString(ir.metromax.R.string.site_download))
        if (adminUpdate) {
            download.assertDoesNotExist()
            rule.onNodeWithText("metromaxiran.ir", substring = true).assertDoesNotExist()
            rule.onNodeWithText(activity.getString(ir.metromax.R.string.settings_admin_update_pc)).assertExists()
        } else {
            if (page != "about") download.assertExists()
            if (page != "optional") rule.onNodeWithText("metromaxiran.ir", substring = true).assertExists()
        }
        val node = if (page == "optional") rule.onNode(isDialog()) else rule.onRoot()
        val image = node.captureToImage().asAndroidBitmap()
        activity.openFileOutput("update-preview.png", 0).use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        if (args.getString("openSite") == "true" && !adminUpdate && page == "required") {
            download.performClick()
            rule.waitUntil(5000) { !activity.hasWindowFocus() }
        }
    }
}
