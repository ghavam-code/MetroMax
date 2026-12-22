package ir.metromax.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.settings.AppLocale
import ir.metromax.model.AppLanguage
import ir.metromax.ui.components.ChoiceChip
import ir.metromax.ui.components.SectionCard

/** The app language. Choosing the current language does nothing; another language is stored and applied. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LanguagePicker(
    current: AppLanguage,
    saving: Boolean,
    error: Boolean,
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
                onClick = { if (current != AppLanguage.PERSIAN) onChoose(AppLanguage.PERSIAN) },
                label = stringResource(R.string.language_persian),
                enabled = !saving
            )
            ChoiceChip(
                selected = current == AppLanguage.ENGLISH,
                onClick = { if (current != AppLanguage.ENGLISH) onChoose(AppLanguage.ENGLISH) },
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
