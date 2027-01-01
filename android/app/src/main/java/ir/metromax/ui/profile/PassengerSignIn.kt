package ir.metromax.ui.profile

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.online.*
import ir.metromax.profile.LoginForm
import ir.metromax.profile.Validators
import ir.metromax.ui.components.SectionCard
import kotlinx.coroutines.delay

private const val CODE_LENGTH = 6
private const val TICK = 250L

/** Guest and signed-in recovery use the same staged screens and server proof. */
@Composable
internal fun PassengerSignIn(flow: AccountFlow, submit: Submit, receipt: suspend (String) -> StepStatus = {
    StepStatus(ir.metromax.online.LoginReply.OFFLINE)
}) = with(flow) {
    LaunchedEffect(stage, matchOp, sendOp, verifyOp, setOp) { reconcile(receipt) }
    val mode = entry
    val sent = expires != 0L || stage == "code"
    val password = mode == Entry.PASSWORD
    var secret by remember(mode, sent, setting, replacing) { mutableStateOf("") }
    var repeated by remember(mode, setting) { mutableStateOf("") }
    BackHandler(enabled = mode != null) { if (!busy) choose(null) }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (mode == null) {
            LoginHeader()
            if (saved) Text(stringResource(R.string.profile_saved))
            LoginMessage(result, false, false)
            LoginChoices { choose(it) }
            return@Column
        }
        SectionCard(stringResource(mode.label)) {
            if (!password && !saved) Text(stringResource(when {
                setting -> R.string.profile_step_secret
                sent -> R.string.profile_step_code
                else -> R.string.profile_step_identity
            }), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            when {
                saved -> Text(stringResource(R.string.profile_number_saved))
                setting -> {
                    Text(stringResource(R.string.profile_first_password))
                    LoginInput(secret, R.string.profile_new, !busy, true) { secret = it }
                    LoginInput(repeated, R.string.profile_repeat, !busy, true) { repeated = it }
                    Button({
                        if (secret != repeated || !LoginForm.password(secret)) result = LoginReply.WEAK
                        else {
                            request(LoginAction.SET, secret, submit)
                            secret = ""
                            repeated = ""
                        }
                    }, enabled = !busy) { Text(stringResource(R.string.profile_set)) }
                }
                sent -> CodeStep(flow, submit)
                else -> {
                    if (replacing) Text(stringResource(R.string.profile_change_note))
                    if (mode == Entry.RECOVER) Text(stringResource(R.string.profile_recover_note))
                    if (!replacing) LoginInput(who, if (password) R.string.profile_username else R.string.profile_national_id, !busy && grant.isEmpty()) { who = it }
                    if (password) LoginInput(secret, R.string.profile_password, !busy, true) { secret = it }
                    else LoginInput(mobile, if (replacing) R.string.profile_new_number else R.string.profile_mobile, !busy && grant.isEmpty()) { mobile = it }
                    if (replacing && grant.isEmpty()) LoginInput(secret, R.string.profile_old, !busy, true) { secret = it }
                    if (mode == Entry.REGISTER) {
                        Text(stringResource(R.string.profile_identity_reason), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.profile_otp_rule), style = MaterialTheme.typography.bodySmall)
                    }
                    Button({
                        if (password && (LoginForm.identifier(who) == null || secret.isEmpty()) ||
                            replacing && (secret.isBlank() || !Validators.mobile(mobile)) ||
                            !password && !replacing && (!Validators.nationalId(who) || !Validators.mobile(mobile))) result = LoginReply.INVALID
                        else {
                            request(if (password) LoginAction.PASSWORD else LoginAction.SEND, secret, submit)
                            secret = ""
                        }
                    }, enabled = !busy && (!replacing || grant.isNotEmpty() || secret.isNotBlank()), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (password) R.string.profile_enter else if (replacing && grant.isEmpty()) R.string.profile_match_send else R.string.profile_send_code))
                    }
                    if (password) TextButton({
                        LoginForm.identifier(who)?.takeIf { Validators.mobile(it) && !Validators.nationalId(it) }?.let {
                            mobile = it
                            who = ""
                        }
                        choose(Entry.RECOVER)
                    }, enabled = !busy) { Text(stringResource(R.string.profile_reset)) }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (busy && sent) Text(stringResource(R.string.profile_check_code))
            else if (busy && replacing)
                Text(stringResource(R.string.profile_check_progress))
            if (!busy) LoginMessage(result, password || replacing && !sent, !sent && !password && !setting)
            AttemptTimer(retry)
            if (retry > 0) Text(stringResource(R.string.profile_attempt_rule), style = MaterialTheme.typography.bodySmall)
        }
        TextButton({ choose(null) }, enabled = !busy) { Text(stringResource(R.string.profile_return_menu)) }
    }
}

/** Show only the submitted destination. Monotonic time includes sleep and ignores clock edits. */
@Composable
private fun CodeStep(flow: AccountFlow, submit: Submit) = with(flow) {
    var code by remember(expires) { mutableStateOf("") }
    var now by remember(expires) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(expires, retry) {
        while (now < maxOf(expires, resend, retry)) {
            delay(TICK)
            now = SystemClock.elapsedRealtime()
        }
    }
    val ltr = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr)
    Text(stringResource(if (expires != 0L) R.string.profile_code_sent else R.string.profile_code_destination))
    Text(mobile, style = ltr)
    val expired = expires != 0L && (now >= expires || result == LoginReply.EXPIRED || result == LoginReply.CONFLICT)
    if (expires == 0L) Text(stringResource(R.string.profile_resume))
    else if (expired) Text(stringResource(R.string.profile_expired), color = MaterialTheme.colorScheme.error)
    else {
        Text(stringResource(R.string.profile_validity))
        Text(LoginForm.countdown(expires, now), style = ltr)
        LoginInput(code, R.string.profile_code, !busy) {
            if (result == LoginReply.WRONG) result = null
            code = Validators.latin(it).filter { digit -> digit in '0'..'9' }.take(CODE_LENGTH)
        }
        Button({ request(LoginAction.VERIFY, code, submit); code = "" },
            enabled = !busy && code.length == CODE_LENGTH && now >= retry) {
            Text(stringResource(R.string.profile_login_confirm))
        }
    }
    if (result == LoginReply.UNKNOWN) return@with
    val ready = maxOf(resend, retry)
    TextButton({ request(LoginAction.SEND, "", submit) }, enabled = !busy && expires != 0L && now >= ready) {
        Text(if (now >= ready) stringResource(R.string.profile_again)
            else stringResource(R.string.profile_resend_in, LoginForm.countdown(ready, now)))
    }
}
