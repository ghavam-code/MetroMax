package ir.metromax.ui.profile

import android.os.SystemClock
import androidx.compose.runtime.*
import ir.metromax.online.*
import ir.metromax.profile.Validators
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal typealias Submit = suspend (LoginRequest) -> LoginReply

/** Process memory only. Retain the challenge across navigation, never the entered password or PIN. */
internal class AccountFlow(
    private val scope: CoroutineScope,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime
) {
    var security by mutableStateOf(false)
    var entry by mutableStateOf<Entry?>(null)
    var who by mutableStateOf("")
    var mobile by mutableStateOf("")
    var grant by mutableStateOf("")
    var expires by mutableLongStateOf(0L)
    var resend by mutableLongStateOf(0L)
    var retry by mutableLongStateOf(0L)
    var busy by mutableStateOf(false)
    var result by mutableStateOf<LoginReply?>(null)
    var saved by mutableStateOf(false)
    val replacing get() = entry == Entry.CHANGE
    val setting get() = grant.isNotEmpty() && !replacing

    /** Discard proofs on explicit cancellation or switching purpose. */
    fun choose(next: Entry?) {
        entry = next
        grant = ""
        expires = 0
        resend = 0
        retry = 0
        saved = false
        result = null
        if (next == null) {
            mobile = ""
            who = ""
        }
    }

    /** Serialize submissions across recompositions. Anchor deadlines before the network round trip. */
    fun request(action: LoginAction, secret: String, submit: Submit) {
        val start = elapsed()
        if (busy || start < retry || action == LoginAction.SEND && start < resend) return
        val purpose = entry?.purpose ?: return
        val needsMatch = replacing && action == LoginAction.SEND && grant.isEmpty()
        val wait: (Long) -> Unit = { retry = elapsed() + it * SECOND }
        busy = true
        scope.launch {
            try {
                if (needsMatch) {
                    val check = LoginRequest(action, who, mobile, secret, "match", onWait = wait)
                    result = submit(check)
                    if (result != LoginReply.OK || check.permit.isBlank()) return@launch
                    grant = check.permit
                }
                val input = LoginRequest(action, who, mobile, if (needsMatch) "" else secret, purpose,
                    grant = grant, resending = expires != 0L && action == LoginAction.SEND, onWait = wait)
                result = submit(input)
                if (replacing && result == LoginReply.EXPIRED) {
                    grant = ""
                    expires = 0
                    resend = 0
                }
                if (result == LoginReply.MATCH) {
                    choose(Entry.PASSWORD)
                    result = LoginReply.MATCH
                }
                if (result == LoginReply.ENDED) {
                    security = false
                    choose(null)
                    result = LoginReply.ENDED
                }
                if (result != LoginReply.OK) return@launch
                when (action) {
                    LoginAction.SEND -> {
                        mobile = requireNotNull(Validators.normalizeMobile(input.mobile))
                        expires = maxOf(start, input.anchor) + input.ttl * SECOND
                        resend = maxOf(start, input.anchor) + input.resend * SECOND
                    }
                    LoginAction.VERIFY -> {
                        expires = 0
                        resend = 0
                        grant = input.permit
                        if (purpose == "change") saved = true
                    }
                    LoginAction.SET, LoginAction.PASSWORD -> {
                        choose(null)
                        security = false
                        saved = purpose == "recover"
                    }
                    else -> Unit
                }
            } finally { busy = false }
        }
    }

    private companion object { const val SECOND = 1000L }
}
