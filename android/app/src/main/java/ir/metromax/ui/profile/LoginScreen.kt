package ir.metromax.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ir.metromax.BuildConfig
import ir.metromax.R
import ir.metromax.profile.LoginPreview
import ir.metromax.profile.Validators
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.lineInk
import ir.metromax.util.format.persianDigits

private const val VISIBLE_DIGITS = 4

/** Keep guest access to the profile while making the one-time offer easy to find. */
@Composable
internal fun LoginCard(open: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = BoardBg, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CardGiftcard, null, tint = BoardAccent)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.profile_welcome_offer), color = BoardAccent,
                    style = MaterialTheme.typography.titleMedium)
            }
            Button(onClick = open, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = lineInk(MetroYellow))) {
                Text(stringResource(R.string.profile_login))
            }
        }
    }
}

/** Personal inputs deliberately stay out of saved state. Only debug builds offer the simulated SMS step. */
@Composable
internal fun LoginScreen(preview: LoginPreview, close: () -> Unit) {
    var mobile by remember { mutableStateOf("") }
    var national by remember { mutableStateOf("") }
    var challenge by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<LoginPreview.Result?>(null) }
    var invalid by remember { mutableStateOf(false) }
    var changeNumber by remember { mutableStateOf(false) }
    DisposableEffect(preview) { onDispose { preview.cancel() } }
    val edit = {
        preview.cancel()
        code = ""
        challenge = null
        result = null
        invalid = false
    }
    BackHandler { if (challenge != null) edit() else close() }
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(Icons.Default.Lock, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.profile_login), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.profile_welcome_rule), style = MaterialTheme.typography.bodyMedium)
        if (!BuildConfig.DEBUG) {
            Text(stringResource(R.string.profile_login_unavailable))
        } else {
            Text(stringResource(R.string.profile_preview), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val sent = challenge
            val outcome = result
            if (sent == null) {
                LoginField(mobile, R.string.profile_mobile, invalid && !Validators.mobile(mobile)) { mobile = it }
                LoginField(national, R.string.profile_national_id, invalid && !Validators.nationalId(national)) { national = it }
                Text(stringResource(R.string.profile_identity_reason), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (invalid) Text(stringResource(R.string.kyc1_invalid), color = MaterialTheme.colorScheme.error)
                Button(onClick = {
                    challenge = preview.request(national, mobile)
                    invalid = challenge == null
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.profile_send_code)) }
                TextButton(onClick = { changeNumber = !changeNumber }) {
                    Text(stringResource(R.string.profile_change_mobile))
                }
                if (changeNumber) Text(stringResource(R.string.profile_mobile_help))
            } else if (outcome == null || outcome == LoginPreview.Result.WRONG) {
                Text(stringResource(R.string.profile_preview_code,
                    persianDigits(mobile.takeLast(VISIBLE_DIGITS)), persianDigits(sent)))
                LoginField(code, R.string.profile_code, outcome != null) { code = it }
                if (outcome != null) Text(stringResource(R.string.profile_login_wrong), color = MaterialTheme.colorScheme.error)
                Button(onClick = { result = preview.confirm(code) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.profile_login_confirm))
                }
                TextButton(onClick = edit) { Text(stringResource(R.string.profile_login_edit)) }
            } else {
                val message = when (outcome) {
                    LoginPreview.Result.NEW -> R.string.profile_preview_new
                    LoginPreview.Result.RETURNING -> R.string.profile_preview_return
                    else -> R.string.profile_preview_conflict
                }
                Text(stringResource(message), style = MaterialTheme.typography.titleMedium)
            }
        }
        OutlinedButton(onClick = close, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.profile_login_back))
        }
    }
}

/** Use the numeric keyboard while allowing pasted Persian digits and international mobile prefixes. */
@Composable
private fun LoginField(value: String, label: Int, invalid: Boolean, change: (String) -> Unit) {
    OutlinedTextField(
        value, change, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(label)) }, isError = invalid,
        keyboardOptions = KeyboardOptions(keyboardType = if (label == R.string.profile_mobile) KeyboardType.Phone else KeyboardType.Number)
    )
}
