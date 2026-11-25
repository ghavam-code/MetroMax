package ir.metromax.ui.profile

import ir.metromax.ui.components.ActionRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.profile.Profile
import ir.metromax.profile.Validators
import ir.metromax.ui.components.SectionCard

@Composable
internal fun PersonalCard(profile: Profile, onSave: (String, String, String, String) -> Unit) {
    var first by rememberSaveable(profile.firstName) { mutableStateOf(profile.firstName) }
    var last by rememberSaveable(profile.lastName) { mutableStateOf(profile.lastName) }
    var nid by rememberSaveable(profile.nationalId) { mutableStateOf(profile.nationalId) }
    var mobile by rememberSaveable(profile.mobile) { mutableStateOf(profile.mobile) }
    val nidOk = nid.isEmpty() || Validators.nationalId(nid)
    val mobileOk = mobile.isEmpty() || Validators.mobile(mobile)
    val changed = first != profile.firstName || last != profile.lastName || nid != profile.nationalId || mobile != profile.mobile

    SectionCard(stringResource(R.string.profile_personal)) {
        // Side by side; one under the other when a large font leaves too little room for the labels.
        ActionRow(
            { m -> OutlinedTextField(first, { first = it }, label = { Text(stringResource(R.string.profile_first)) }, singleLine = true, modifier = m) },
            { m -> OutlinedTextField(last, { last = it }, label = { Text(stringResource(R.string.profile_last)) }, singleLine = true, modifier = m) },
            minWidth = 140.dp,
        )
        OutlinedTextField(nid, { nid = it.take(10) }, label = { Text(stringResource(R.string.profile_national_id)) }, singleLine = true,
            isError = !nidOk, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
            supportingText = { if (!nidOk) Text(stringResource(R.string.profile_national_id_bad)) })
        OutlinedTextField(mobile, { mobile = it.take(14) }, label = { Text(stringResource(R.string.profile_mobile)) }, singleLine = true,
            isError = !mobileOk, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
            supportingText = { if (!mobileOk) Text(stringResource(R.string.profile_mobile_bad)) })
        Text(stringResource(R.string.profile_privacy), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(
            onClick = { onSave(first.trim(), last.trim(), Validators.normalizeNationalId(nid), Validators.normalizeMobile(mobile) ?: mobile.trim()) },
            enabled = changed && nidOk && mobileOk, modifier = Modifier.padding(top = 8.dp),
        ) { Text(stringResource(R.string.shops_save)) }
    }
}
