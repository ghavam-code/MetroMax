package ir.metromax.ui.profile

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.online.*
import ir.metromax.profile.LoginForm
import ir.metromax.profile.Validators
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Password changes require fresh proof of ownership. Keep secrets out of saved instance state. */
@Composable
internal fun AccountActions(submit: Submit) {
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<LoginReply?>(null) }
    val scope = rememberCoroutineScope()
    fun run(action: LoginAction) {
        if (busy) return
        if (action == LoginAction.SET && (!LoginForm.password(password) || repeated != password)) {
            result = LoginReply.WEAK
            return
        }
        busy = true
        scope.launch {
            try {
                result = submit(LoginRequest(action, secret = if (action == LoginAction.SET) password else ""))
                password = ""
                repeated = ""
            } finally { busy = false }
        }
    }
    SectionCard(stringResource(R.string.profile_set)) {
        Text(stringResource(R.string.profile_reauth), style = MaterialTheme.typography.bodySmall)
        LoginInput(password, R.string.profile_password, !busy, true) { password = it }
        LoginInput(repeated, R.string.profile_repeat, !busy, true) { repeated = it }
        Button(onClick = { run(LoginAction.SET) }, enabled = !busy) { Text(stringResource(R.string.profile_set)) }
        if (result == LoginReply.OK) Text(stringResource(R.string.profile_saved))
        LoginMessage(result, true, false)
        if (exiting) {
            Text(stringResource(R.string.profile_exit_confirm))
            TextButton(onClick = { exiting = false }, enabled = !busy) { Text(stringResource(R.string.profile_stay)) }
        }
        TextButton(onClick = { if (exiting) run(LoginAction.LOGOUT) else exiting = true }, enabled = !busy) {
            Text(stringResource(R.string.profile_sign_out))
        }
    }
}

