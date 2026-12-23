package ir.metromax.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.settings.AppLocale
import ir.metromax.model.AppLanguage
import ir.metromax.model.LanguageRetry
import ir.metromax.ui.components.ChoiceChip
import ir.metromax.ui.components.SectionCard

/**
 * The app language. Choosing another language stores and applies it. The same language is
 * chosen again only when a previous apply is unfinished; a completed apply does nothing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LanguagePicker(
    current: AppLanguage,
    saving: Boolean,
    error: Boolean,
    applyComplete: Boolean,
    retryLanguage: AppLanguage? = null,
    onChoose: (AppLanguage) -> Unit,
) {
    SectionCard(stringResource(R.string.settings_language)) {
        Text(
            stringResource(R.string.settings_language_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                selected = current == AppLanguage.PERSIAN,
                onClick = { if (current != AppLanguage.PERSIAN || !applyComplete) onChoose(AppLanguage.PERSIAN) },
                label = stringResource(R.string.language_persian),
                enabled = !saving
            )
            ChoiceChip(
                selected = current == AppLanguage.ENGLISH,
                onClick = { if (current != AppLanguage.ENGLISH || !applyComplete) onChoose(AppLanguage.ENGLISH) },
                label = stringResource(R.string.language_english),
                enabled = !saving
            )
        }
        if (error) {
            Text(
                stringResource(
                    if (AppLocale.current == AppLanguage.ENGLISH) R.string.language_save_error_en
                    else R.string.language_save_error
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            Text(
                stringResource(R.string.language_retry_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { onChoose(LanguageRetry.target(retryLanguage, current)) },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.language_retry))
            }
        }
        if (current == AppLanguage.ENGLISH) {
            Text(
                stringResource(R.string.settings_speak_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
