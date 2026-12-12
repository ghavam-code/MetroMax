package ir.metromax.ui.profile

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.profile.Profile
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.components.SectionCard

/**
 * The name only (owner, Dec 2026: the national code and mobile live in verification step 1). A name once given never
 * becomes empty again: a field left blank takes back the name it had.
 */
@Composable
internal fun PersonalCard(profile: Profile, onSave: (String, String) -> Unit) {
    var first by rememberSaveable(profile.firstName) { mutableStateOf(profile.firstName) }
    var last by rememberSaveable(profile.lastName) { mutableStateOf(profile.lastName) }
    var restored by rememberSaveable { mutableStateOf(false) }
    val changed = first != profile.firstName || last != profile.lastName

    SectionCard(stringResource(R.string.profile_personal)) {
        // Side by side; one under the other when a large font leaves too little room for the labels.
        ActionRow(
            { m ->
                OutlinedTextField(
                    first,
                    { first = it; restored = false },
                    label = { Text(stringResource(R.string.profile_first)) },
                    singleLine = true,
                    modifier = m
                )
            },
            { m ->
                OutlinedTextField(
                    last,
                    { last = it; restored = false },
                    label = { Text(stringResource(R.string.profile_last)) },
                    singleLine = true,
                    modifier = m
                )
            },
            minWidth = 140.dp,
        )
        if (restored) Text(
            stringResource(R.string.profile_name_kept),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
        Text(
            stringResource(R.string.profile_privacy),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
            onClick = {
                val f = first.trim().ifEmpty { profile.firstName }
                val l = last.trim().ifEmpty { profile.lastName }
                restored = (first.isBlank() && f.isNotEmpty()) || (last.isBlank() && l.isNotEmpty())
                first = f; last = l
                onSave(f, l)
            },
            enabled = changed, modifier = Modifier.padding(top = 8.dp),
        ) { Text(stringResource(R.string.shops_save)) }
    }
}
