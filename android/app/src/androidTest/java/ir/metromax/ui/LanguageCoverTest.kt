package ir.metromax.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.model.AppLanguage
import ir.metromax.ui.theme.MetroTheme
import org.junit.Rule
import org.junit.Test

/** The switching cover shows the bilingual label on both themes and keeps it in the accessibility tree. */
class LanguageCoverTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun darkCoverShowsReadableSwitchLabel() {
        show(ThemeMode.DARK)
        val label = rule.activity.getString(R.string.language_changing)
        rule.onNodeWithText(label).assertIsDisplayed()
        rule.onNodeWithContentDescription(label).assertIsDisplayed()
    }

    @Test
    fun lightCoverShowsReadableSwitchLabel() {
        show(ThemeMode.LIGHT)
        val label = rule.activity.getString(R.string.language_changing)
        rule.onNodeWithText(label).assertIsDisplayed()
    }

    private fun show(mode: ThemeMode) {
        rule.setContent {
            MetroTheme(mode, AppLanguage.ENGLISH) {
                LanguageSwitchCover()
            }
        }
    }
}
