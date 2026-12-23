package ir.metromax.ui.intro

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.settings.AppLocale
import ir.metromax.model.AppLanguage
import ir.metromax.model.DeviceLanguage
import ir.metromax.ui.Logo
import ir.metromax.ui.components.CenteredPage
import ir.metromax.ui.components.ChoiceChip

/**
 * Fresh-install language page, shown before the welcome. It stays bilingual so the passenger
 * can read it before a language is confirmed. Closing the app without confirming shows it again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LanguageScreen(
    saving: Boolean,
    error: Boolean,
    onSelectionChanged: () -> Unit = {},
    onConfirm: (AppLanguage) -> Unit,
) {
    val activity = LocalActivity.current
    val context = LocalContext.current
    var chosen by rememberSaveable {
        mutableStateOf(DeviceLanguage.preselect(AppLocale.systemLanguageTag(context)).tag)
    }
    val language = AppLanguage.of(chosen)
    fun choose(next: AppLanguage) {
        if (chosen == next.tag) return
        chosen = next.tag
        onSelectionChanged()
    }
    BackHandler { activity?.finish() }
    CompositionLocalProvider(
        LocalLayoutDirection provides if (language.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            CenteredPage {
                Logo(88)
                Spacer(Modifier.height(24.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Title(stringResource(R.string.language_title))
                    Body(stringResource(R.string.language_hint))
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        stringResource(R.string.language_title_en),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Body(stringResource(R.string.language_hint_en))
                }
                Spacer(Modifier.height(16.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    ChoiceChip(
                        selected = language == AppLanguage.PERSIAN,
                        onClick = { choose(AppLanguage.PERSIAN) },
                        label = stringResource(R.string.language_persian),
                        enabled = !saving
                    )
                    ChoiceChip(
                        selected = language == AppLanguage.ENGLISH,
                        onClick = { choose(AppLanguage.ENGLISH) },
                        label = stringResource(R.string.language_english),
                        enabled = !saving
                    )
                }
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { onConfirm(language) },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.language_continue_both))
                }
                if (error) {
                    Spacer(Modifier.height(16.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Body(stringResource(R.string.language_save_error))
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Body(stringResource(R.string.language_save_error_en))
                    }
                    Button(
                        onClick = { onConfirm(language) },
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.language_retry))
                    }
                }
            }
        }
    }
}
