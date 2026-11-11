package ir.metroyab.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ir.metroyab.R
import ir.metroyab.profile.AccountResult
import ir.metroyab.profile.Profile
import ir.metroyab.profile.Validators
import ir.metroyab.ui.components.Banner
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.util.format.persianDigits
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.delay

@Composable
internal fun IdentityCard(vm: ProfileViewModel, profile: Profile) {
    var code by rememberSaveable { mutableStateOf("") }
    var codeSent by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val needsServer = stringResource(R.string.account_needs_server)
    val ready = Validators.mobile(profile.mobile)
    val resources = LocalResources.current
    // A new SMS code only every minute (the server limits it too).
    var resendAt by rememberSaveable { mutableStateOf(0L) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(resendAt) { while (System.currentTimeMillis() < resendAt) { now = System.currentTimeMillis(); delay(1_000) }; now = System.currentTimeMillis() }
    val wait = ((resendAt - now + 999) / 1000).coerceAtLeast(0).toInt()
    var busy by remember { mutableStateOf(false) }
    fun show(r: AccountResult, onOk: () -> Unit = {}) {
        busy = false
        message = when (r) {
            AccountResult.Ok -> null.also { onOk() }
            AccountResult.NeedsServer -> needsServer
            is AccountResult.Failed -> resources.getString(when (r.reason) {
                "wrong_code" -> R.string.account_err_wrong_code
                "expired" -> R.string.account_err_expired
                "mismatch" -> R.string.account_err_mismatch
                "rate_limited" -> R.string.account_err_rate_limited
                "provider_down" -> R.string.account_err_provider_down
                "session" -> R.string.account_err_session
                "network" -> R.string.account_err_network
                else -> R.string.account_err_server
            })
        }
    }
    SectionCard(stringResource(R.string.profile_identity)) {
        StepRow(stringResource(R.string.profile_step_mobile, persianDigits(profile.mobile.ifEmpty { "—" })), profile.mobileVerified)
        StepRow(stringResource(R.string.profile_step_shahkar), profile.identityVerified)
        if (!vm.accountOnline) Text(stringResource(R.string.account_offline), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
        if (!profile.mobileVerified) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    busy = true
                    vm.account({ requestCode(profile.mobile) }) { show(it) { codeSent = true; code = ""; resendAt = System.currentTimeMillis() + 60_000 } }
                }, enabled = ready && wait == 0 && !busy) {
                    Text(if (wait > 0) stringResource(R.string.profile_resend_wait, persianDigits(wait)) else stringResource(R.string.profile_send_code))
                }
                if (codeSent) {
                    OutlinedTextField(code, { code = it.take(6) }, label = { Text(stringResource(R.string.profile_code)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
            }
            if (codeSent) Button(onClick = {
                busy = true
                vm.account({ verifyCode(profile.mobile, Validators.latin(code)) }) { show(it) { vm.updateProfile { p -> p.copy(mobileVerified = true) } } }
            }, enabled = code.length >= 4 && !busy) { Text(stringResource(R.string.profile_verify)) }
        } else if (!profile.identityVerified) {
            Button(onClick = {
                busy = true
                vm.account({ verifyIdentity(profile.nationalId, profile.mobile) }) { r ->
                    // The server's session ended: the mobile has to be confirmed by SMS again.
                    if (r == AccountResult.Failed("session")) vm.updateProfile { p -> p.copy(mobileVerified = false) }
                    show(r) { vm.updateProfile { p -> p.copy(identityVerified = true) } }
                }
            }, enabled = Validators.nationalId(profile.nationalId) && !busy) { Text(stringResource(R.string.profile_verify_identity)) }
            if (!Validators.nationalId(profile.nationalId)) Text(stringResource(R.string.profile_need_national_id), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        message?.let { Banner(it) }
    }
}

@Composable
private fun StepRow(text: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Icon(if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
            tint = if (done) Color(0xFF43A047) else MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
