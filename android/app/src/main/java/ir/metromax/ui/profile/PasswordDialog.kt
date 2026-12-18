package ir.metromax.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.online.*
import ir.metromax.profile.LoginForm
import kotlinx.coroutines.launch

/** Each security operation has its own screen behind device authentication. */
@Composable
internal fun AccountSecurity(flow: AccountFlow, submit: Submit, receipt: suspend (String) -> StepStatus = {
    StepStatus(LoginReply.OFFLINE)
}) {
    var change by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf(false) }
    if (flow.entry != null) {
        PassengerSignIn(flow, submit, receipt)
        return
    }
    fun back() {
        if (change || session) { change = false; session = false }
        else flow.security = false
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.profile_security), style = MaterialTheme.typography.headlineSmall)
        when {
            change -> ChangePassword(submit) { flow.choose(Entry.RECOVER) }
            session -> {
                Text(stringResource(R.string.profile_single))
                SessionActions(submit) { flow.discard() }
            }
            else -> {
                OutlinedButton({ change = true }) { Text(stringResource(R.string.profile_set)) }
                OutlinedButton({ flow.choose(Entry.RECOVER) }) { Text(stringResource(R.string.profile_reset)) }
                OutlinedButton({ flow.choose(Entry.CHANGE) }) { Text(stringResource(R.string.profile_change_mobile)) }
                OutlinedButton({ session = true }) { Text(stringResource(R.string.profile_device)) }
            }
        }
        TextButton(::back) { Text(stringResource(R.string.profile_return_menu)) }
    }
}

/** The active session identifies the account. Only the server verifies the current secret. */
@Composable
private fun ChangePassword(submit: Submit, recover: () -> Unit) {
    var old by remember { mutableStateOf("") }
    var fresh by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<LoginReply?>(null) }
    var busy by remember { mutableStateOf(false) }
    var retry by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()
    if (result == LoginReply.OK) {
        Text(stringResource(R.string.profile_saved))
        return
    }
    LoginInput(old, R.string.profile_old, !busy, true) { old = it }
    LoginInput(fresh, R.string.profile_new, !busy, true) { fresh = it }
    LoginInput(repeated, R.string.profile_repeat, !busy, true) { repeated = it }
    LoginMessage(result, true, false)
    AttemptTimer(retry)
    Button({
        if (!LoginForm.password(fresh) || repeated != fresh) result = LoginReply.WEAK
        else {
            busy = true
            scope.launch {
                try {
                    result = submit(LoginRequest(LoginAction.CHANGE, old = old, secret = fresh,
                        onWait = { retry = retryDeadline(it) }))
                } finally {
                    old = ""
                    fresh = ""
                    repeated = ""
                    busy = false
                }
            }
        }
    }, enabled = !busy && old.isNotEmpty()) { Text(stringResource(R.string.profile_set)) }
    TextButton(recover, enabled = !busy) { Text(stringResource(R.string.profile_reset)) }
}
