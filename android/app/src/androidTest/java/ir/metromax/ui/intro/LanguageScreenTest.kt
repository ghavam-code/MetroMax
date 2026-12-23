package ir.metromax.ui.intro

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ir.metromax.R
import ir.metromax.model.AppLanguage
import ir.metromax.ui.theme.MetroTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The first-run continue and retry buttons apply the chip the passenger can see. */
class LanguageScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun retryAfterEnglishFailureAppliesEnglish() {
        val applied = mutableListOf<AppLanguage>()
        show(error = true, onConfirm = { applied += it })
        rule.onNodeWithText(label(R.string.language_english)).performClick()
        rule.onNodeWithText(label(R.string.language_retry)).performClick()
        rule.runOnIdle { assertEquals(listOf(AppLanguage.ENGLISH), applied) }
    }

    @Test
    fun changingToPersianAfterEnglishFailureAppliesPersian() {
        var error by mutableStateOf(true)
        val applied = mutableListOf<AppLanguage>()
        rule.setContent {
            MetroTheme {
                LanguageScreen(
                    saving = false,
                    error = error,
                    onSelectionChanged = { error = false },
                    onConfirm = { applied += it },
                )
            }
        }
        rule.onNodeWithText(label(R.string.language_english)).performClick()
        rule.onNodeWithText(label(R.string.language_persian)).performClick()
        rule.onNodeWithText(label(R.string.language_continue_both)).performClick()
        rule.runOnIdle { assertEquals(listOf(AppLanguage.PERSIAN), applied) }
    }

    @Test
    fun continueAndRetryUseTheSameVisibleChoice() {
        val applied = mutableListOf<AppLanguage>()
        show(error = true, onConfirm = { applied += it })
        rule.onNodeWithText(label(R.string.language_persian)).performClick()
        rule.onNodeWithText(label(R.string.language_continue_both)).assertIsDisplayed()
        rule.onNodeWithText(label(R.string.language_retry)).performClick()
        rule.runOnIdle { assertEquals(AppLanguage.PERSIAN, applied.single()) }
    }

    private fun show(error: Boolean, onConfirm: (AppLanguage) -> Unit) {
        rule.setContent {
            MetroTheme {
                LanguageScreen(saving = false, error = error, onConfirm = onConfirm)
            }
        }
    }

    private fun label(id: Int) = rule.activity.getString(id)
}
