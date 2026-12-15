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

private const val SECOND = 1000L
private const val CODE_LENGTH = 6
private const val VISIBLE = 4
internal typealias Submit = suspend (LoginRequest) -> LoginReply

/** A guest sees just the sign-in flow. The server owns expiry even if the device clock changes. */
@Composable
internal fun PassengerSignIn(submit: Submit) {
    var mode by remember { mutableStateOf<Entry?>(null) }
    var retry by remember { mutableLongStateOf(0L) }
    var mask by remember { mutableStateOf("") }
    val password = mode == Entry.PASSWORD
    var who by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var deadline by remember { mutableLongStateOf(0L) }
    var left by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<LoginReply?>(null) }
    val scope = rememberCoroutineScope()
    val sent = deadline != 0L
    LaunchedEffect(deadline) {
        while (deadline > 0) {
            left = ((deadline - SystemClock.elapsedRealtime() + SECOND - 1) / SECOND).toInt().coerceAtLeast(0)
            if (left == 0) break
            delay(SECOND)
        }
    }
    fun choose(next: Entry?) {
        retry = 0L
        mode = next
        deadline = 0L
        secret = ""
        mask = ""
        result = null
        if (next == null) { who = ""; mobile = "" }
        if (next == Entry.CHANGE) mobile = ""
    }
    androidx.activity.compose.BackHandler(enabled = mode != null && !busy) {
        if (sent) choose(mode) else choose(null)
    }
    fun send(action: LoginAction) {
        if (busy || SystemClock.elapsedRealtime() < retry) return
        if (!password && (!Validators.nationalId(who) || !Validators.mobile(mobile))) {
            result = LoginReply.INVALID
            return
        }
        if (password && (LoginForm.identifier(who) == null || secret.isEmpty())) {
            result = LoginReply.INVALID
            return
        }
        busy = true
        scope.launch {
            try {
                mask = ""
                var received = ""
                result = submit(LoginRequest(action, who, mobile, secret, mode?.purpose.orEmpty(),
                    onWait = { retry = retryDeadline(it) }) { received = it })
                mask = received
                if (result == LoginReply.MATCH) {
                    choose(Entry.PASSWORD)
                    result = LoginReply.MATCH
                }
                if (action == LoginAction.SEND && result == LoginReply.OK) {
                    deadline = SystemClock.elapsedRealtime() + LoginForm.CODE_SECONDS * SECOND
                    left = LoginForm.CODE_SECONDS
                }
                secret = ""
            } finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LoginHeader()
        val entry = mode
        if (entry == null) {
            LoginChoices { choose(it) }
            return@Column
        }
        SectionCard(stringResource(entry.label)) {
            if (sent) {
                Text(if (left == 0) stringResource(R.string.profile_expired) else stringResource(
                    R.string.profile_otp_left, persianDigits(mobile.takeLast(VISIBLE)), persianDigits(left)))
                LoginInput(secret, R.string.profile_code, !busy) {
                    secret = Validators.latin(it).filter(Char::isDigit).take(CODE_LENGTH)
                }
                Button(onClick = { send(LoginAction.VERIFY) }, enabled = !busy && left > 0 && secret.length == CODE_LENGTH) {
                    Text(stringResource(R.string.profile_login_confirm))
                }
                TextButton(onClick = { send(LoginAction.SEND) },
                    enabled = !busy && left <= LoginForm.CODE_SECONDS - LoginForm.RESEND_SECONDS) {
                    Text(stringResource(R.string.profile_again))
                }
                TextButton(onClick = { deadline = 0; secret = ""; result = null }, enabled = !busy) {
                    Text(stringResource(R.string.profile_login_edit))
                }
            } else {
                if (entry == Entry.CHANGE) Text(stringResource(R.string.profile_change_note))
                if (entry == Entry.RECOVER) Text(stringResource(R.string.profile_recover_note))
                if (!password) LoginInput(mobile, if (entry == Entry.CHANGE) R.string.profile_new_number
                    else R.string.profile_mobile, !busy) { mobile = it; mask = "" }
                LoginInput(who, if (password) R.string.profile_username else R.string.profile_national_id, !busy) { who = it; mask = "" }
                if (password) LoginInput(secret, R.string.profile_password, !busy, true) { secret = it }
                else {
                    Text(stringResource(R.string.profile_identity_reason), style = MaterialTheme.typography.bodySmall)
                    if (entry == Entry.REGISTER) Text(stringResource(R.string.profile_otp_rule), style = MaterialTheme.typography.bodySmall)
                    if (mask.isNotEmpty()) Text(stringResource(R.string.profile_masked, mask))
                }
                Button(onClick = { send(if (password) LoginAction.PASSWORD else LoginAction.SEND) },
                    enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (password) R.string.profile_enter else if (entry == Entry.REGISTER) R.string.profile_next else R.string.profile_send_code))
                }
                if (password) TextButton(onClick = {
                    val id = LoginForm.identifier(who)
                    if (id?.length == 11) { mobile = id; who = "" }
                    choose(Entry.RECOVER)
                }, enabled = !busy) { Text(stringResource(R.string.profile_reset)) }
                if (entry != Entry.CHANGE && (mask.isNotEmpty() || entry == Entry.RECOVER))
                    TextButton(onClick = { choose(Entry.CHANGE) }, enabled = !busy) {
                        Text(stringResource(R.string.profile_change_mobile))
                    }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LoginMessage(result, password, !sent && !password)
            AttemptTimer(retry)
            Text(stringResource(R.string.profile_attempt_rule), style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { choose(null) }, enabled = !busy) { Text(stringResource(R.string.profile_return_menu)) }
    }
}

