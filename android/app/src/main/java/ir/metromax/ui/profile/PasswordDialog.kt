package ir.metromax.ui.profile

import android.os.SystemClock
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
import ir.metromax.profile.Validators
import kotlinx.coroutines.launch

private const val PIN_LENGTH = 6

/** The server consumes a recent OTP once, or verifies both identifiers and the current password. */
@Composable
internal fun PasswordDialog(submit: Submit, close: () -> Unit) {
    var action by remember { mutableStateOf(LoginAction.CHANGE) }
    var national by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var old by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var retry by remember { mutableLongStateOf(0L) }
    var result by remember { mutableStateOf<LoginReply?>(null) }
    var mask by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val setting = action == LoginAction.SET || action == LoginAction.CHANGE
    val saved = result == LoginReply.OK
    fun choose(next: LoginAction) {
        action = next
        old = ""
        password = ""
        repeated = ""
        result = null
        mask = ""
        retry = 0L
    }
    fun run() {
        if (busy || SystemClock.elapsedRealtime() < retry) return
        if (action != LoginAction.SET && (!Validators.nationalId(national) || !Validators.mobile(mobile))) {
            result = LoginReply.INVALID
            return
        }
        if (setting && (!LoginForm.password(password) || repeated != password)) {
            result = LoginReply.WEAK
            return
        }
        busy = true
        scope.launch {
            try {
                var received = ""
                val reply = submit(LoginRequest(action, national, mobile, if (setting) password else old,
                    "recover", old, { retry = retryDeadline(it) }) { received = it })
                old = ""
                mask = received
                if (reply == LoginReply.OK && !setting) {
                    choose(if (action == LoginAction.SEND) LoginAction.VERIFY else LoginAction.SET)
                } else result = reply
            } finally { busy = false }
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.profile_security)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (saved) Text(stringResource(R.string.profile_saved))
                else {
                    if (action == LoginAction.CHANGE || action == LoginAction.SEND) {
                        LoginInput(national, R.string.profile_national_id, !busy) { national = it; mask = "" }
                        LoginInput(mobile, R.string.profile_mobile, !busy) { mobile = it; mask = "" }
                    }
                    if (action == LoginAction.CHANGE) {
                        LoginInput(old, R.string.profile_old, !busy, true) { old = it }
                        TextButton({ choose(LoginAction.SEND) }, enabled = !busy) { Text(stringResource(R.string.profile_reset)) }
                        TextButton({ choose(LoginAction.SET) }, enabled = !busy) { Text(stringResource(R.string.profile_first_password)) }
                    }
                    if (action == LoginAction.VERIFY) {
                        LoginInput(old, R.string.profile_code, !busy) { old = Validators.latin(it).filter(Char::isDigit).take(PIN_LENGTH) }
                        TextButton({ choose(LoginAction.SEND) }, enabled = !busy) { Text(stringResource(R.string.profile_login_edit)) }
                    }
                    if (setting) key(action) {
                        LoginInput(password, R.string.profile_new, !busy, true) { password = it }
                        LoginInput(repeated, R.string.profile_repeat, !busy, true) { repeated = it }
                    }
                    if (mask.isNotEmpty()) Text(stringResource(R.string.profile_masked, mask))
                    LoginMessage(result, setting, action == LoginAction.SEND)
                    AttemptTimer(retry)
                    if (busy) LinearProgressIndicator()
                }
            }
        }, confirmButton = {
            if (!saved) Button(::run, enabled = !busy && (action != LoginAction.VERIFY || old.length == PIN_LENGTH)) {
                Text(stringResource(when (action) {
                    LoginAction.SEND -> R.string.profile_send_code
                    LoginAction.VERIFY -> R.string.profile_login_confirm
                    else -> R.string.profile_set
                }))
            }
        }, dismissButton = { TextButton(close) { Text(stringResource(if (saved) R.string.profile_done else R.string.common_cancel)) } })
}
