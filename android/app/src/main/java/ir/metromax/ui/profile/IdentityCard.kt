package ir.metromax.ui.profile

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.profile.Feature
import ir.metromax.profile.Profile
import ir.metromax.profile.Validators
import ir.metromax.profile.can
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionCard

/**
 * Verification step 1 (owner, Dec 2026): Shahkar alone, through the server, on the national code and mobile typed
 * here. Doing it needs a subscription that is not a gift; once verified it stays when Pro ends, and the two numbers
 * can never be changed again.
 */
@Composable
internal fun IdentityCard(vm: ProfileViewModel, profile: Profile) {
    val note by vm.kycNote.collectAsStateWithLifecycle()
    val busy by vm.kycBusy.collectAsStateWithLifecycle()
    val paid by vm.paidPro.collectAsStateWithLifecycle()
    SectionCard(stringResource(R.string.profile_identity)) {
        StepRow(stringResource(R.string.profile_step_shahkar), profile.verified)
        if (profile.verified) {
            // Fixed for good: shown, never editable.
            if (profile.nationalId.isNotEmpty()) LockedRow(
                stringResource(R.string.profile_national_id),
                profile.nationalId
            )
            if (profile.mobile.isNotEmpty()) LockedRow(
                stringResource(R.string.profile_mobile),
                profile.mobile
            )
            Text(
                stringResource(R.string.kyc1_locked),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        } else {
            var nid by rememberSaveable(profile.nationalId) { mutableStateOf(profile.nationalId) }
            var mobile by rememberSaveable(profile.mobile) { mutableStateOf(profile.mobile) }
            val nidOk = nid.isEmpty() || Validators.nationalId(nid)
            val mobileOk = mobile.isEmpty() || Validators.mobile(mobile)
            val ready =
                nid.isNotEmpty() && mobile.isNotEmpty() && Validators.nationalId(nid) && Validators.mobile(
                    mobile
                )
            // The developer edition's chosen level stands in for the server's word.
            val allowed =
                profile.can(Feature.VERIFY_IDENTITY) && (paid || profile.devAccess != null)
            OutlinedTextField(
                nid,
                { nid = it.take(10) },
                label = { Text(stringResource(R.string.profile_national_id)) },
                singleLine = true,
                isError = !nidOk,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                supportingText = { if (!nidOk) Text(stringResource(R.string.profile_national_id_bad)) })
            OutlinedTextField(
                mobile,
                { mobile = it.take(14) },
                label = { Text(stringResource(R.string.profile_mobile)) },
                singleLine = true,
                isError = !mobileOk,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
                supportingText = { if (!mobileOk) Text(stringResource(R.string.profile_mobile_bad)) })
            Text(
                stringResource(if (allowed) R.string.kyc1_explain else R.string.kyc1_needs_pro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp)
            )
            Button(
                onClick = {
                    vm.verifyShahkar(
                        Validators.normalizeNationalId(nid),
                        Validators.normalizeMobile(mobile) ?: mobile.trim()
                    )
                },
                enabled = allowed && ready && !busy, modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(if (busy) R.string.kyc1_checking else R.string.profile_verify_identity)) }
            if (allowed && !ready) Text(
                stringResource(R.string.profile_need_national_id),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        note?.let { Banner(stringResource(it)) }
    }
}

@Composable
private fun LockedRow(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 3.dp)
    ) {
        Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(8.dp))
        Text("$label: $value", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun StepRow(text: String, done: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 3.dp)
    ) {
        Icon(
            if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
            tint = if (done) Color(0xFF43A047) else MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
