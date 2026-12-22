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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.AppLanguage
import ir.metromax.ui.Logo
import ir.metromax.ui.components.CenteredPage
import ir.metromax.ui.components.ChoiceChip
import java.util.Locale

/**
 * Fresh-install language page, shown before the welcome. It stays bilingual so the passenger
 * can read it before a language is confirmed. Closing the app without confirming shows it again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LanguageScreen(onConfirm: (AppLanguage) -> Unit) {
    val activity = LocalActivity.current
    var chosen by rememberSaveable {
        mutableStateOf(AppLanguage.preselect(Locale.getDefault().language).tag)
    }
    val language = AppLanguage.of(chosen)
    BackHandler { activity?.finish() }
    CompositionLocalProvider(
        LocalLayoutDirection provides if (language.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            CenteredPage {
                Logo(88)
                Spacer(Modifier.height(24.dp))
                Title(stringResource(R.string.language_title))
                Text(
                    stringResource(R.string.language_title_en),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Body(stringResource(R.string.language_hint))
                Body(stringResource(R.string.language_hint_en))
                Spacer(Modifier.height(16.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    ChoiceChip(
                        selected = language == AppLanguage.PERSIAN,
                        onClick = { chosen = AppLanguage.PERSIAN.tag },
                        label = stringResource(R.string.language_persian)
                    )
                    ChoiceChip(
                        selected = language == AppLanguage.ENGLISH,
                        onClick = { chosen = AppLanguage.ENGLISH.tag },
                        label = stringResource(R.string.language_english)
                    )
                }
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { onConfirm(language) },
                    Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(
                            if (language == AppLanguage.ENGLISH) R.string.language_continue_en
                            else R.string.language_continue
                        )
                    )
                }
            }
        }
    }
}
