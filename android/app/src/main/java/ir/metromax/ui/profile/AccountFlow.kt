package ir.metromax.ui.profile

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.*
import ir.metromax.online.*
import ir.metromax.profile.Validators
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.UUID

/** The open step only: purpose, confirmed number and operation ids. Never a password, code or grant. */
internal interface AccountDraft {
    fun read(): String?
    fun write(text: String?)
}

internal class PreferenceDraft(private val prefs: SharedPreferences) : AccountDraft {
    override fun read() = prefs.getString(KEY, null)
    override fun write(text: String?) {
        prefs.edit().apply { if (text == null) remove(KEY) else putString(KEY, text) }.apply()
    }
    private companion object { const val KEY = "step" }
}

internal typealias Submit = suspend (LoginRequest) -> LoginReply

/** Keep the open step across navigation and process death. Never store the password, code or grant. */
internal class AccountFlow(
    private val scope: CoroutineScope,
    private val draft: AccountDraft? = null,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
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
    var matchOp by mutableStateOf<String?>(null)
    var sendOp by mutableStateOf<String?>(null)
    val replacing get() = entry == Entry.CHANGE
    val setting get() = grant.isNotEmpty() && !replacing

    init { restore() }

    /** Discard proofs on explicit cancellation or switching purpose. */
    fun choose(next: Entry?) {
        entry = next
        grant = ""
        expires = 0
        resend = 0
        retry = 0
        saved = false
        result = null
        matchOp = null
        sendOp = null
        if (next == null) {
            mobile = ""
            who = ""
        }
        forget()
    }

    /** Serialize submissions across recompositions. Anchor deadlines before the network round trip. */
    fun request(action: LoginAction, secret: String, submit: Submit) {
        val start = elapsed()
        if (busy || start < retry || action == LoginAction.SEND && start < resend) return
        val purpose = entry?.purpose ?: return
        val needsMatch = replacing && action == LoginAction.SEND && grant.isEmpty()
        val resending = expires != 0L && action == LoginAction.SEND
        if (action == LoginAction.SEND && !resending) {
            if (needsMatch && matchOp == null) matchOp = UUID.randomUUID().toString()
            if (sendOp == null) sendOp = UUID.randomUUID().toString()
            remember()
        }
        val wait: (Long) -> Unit = { retry = elapsed() + it * SECOND }
        busy = true
        scope.launch {
            try {
                if (needsMatch) {
                    val check = LoginRequest(action, who, mobile, secret, "match", onWait = wait, operation = matchOp)
                    result = submit(check)
                    if (result != LoginReply.OK || check.permit.isBlank()) return@launch
                    grant = check.permit
                }
                val input = LoginRequest(action, who, mobile, if (needsMatch) "" else secret, purpose,
                    grant = grant, resending = resending, onWait = wait,
                    operation = if (action == LoginAction.SEND && !resending) sendOp else null)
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
                        matchOp = null
                        sendOp = null
                        remember()
                    }
                    LoginAction.VERIFY -> {
                        expires = 0
                        resend = 0
                        grant = input.permit
                        if (purpose == "change") {
                            saved = true
                            forget()
                        }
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

    /** Restore the open step only. Nothing here contacts the server. */
    private fun restore() {
        val parts = draft?.read()?.split('\t') ?: return
        if (parts.size != 6) { forget(); return }
        val next = runCatching { Entry.valueOf(parts[0]) }.getOrNull() ?: return
        val number = Validators.normalizeMobile(parts[1]) ?: return
        entry = next
        mobile = number
        val exp = parts[2].toLongOrNull() ?: 0L
        val again = parts[3].toLongOrNull() ?: 0L
        if (exp > elapsed()) {
            expires = exp
            resend = again
        }
        matchOp = parts[4].ifBlank { null }
        sendOp = parts[5].ifBlank { null }
    }

    private fun remember() {
        val current = entry ?: return
        val number = Validators.normalizeMobile(mobile) ?: return
        draft?.write(listOf(current.name, number, expires.toString(), resend.toString(),
            matchOp.orEmpty(), sendOp.orEmpty()).joinToString("\t"))
    }

    private fun forget() { draft?.write(null) }

    private companion object { const val SECOND = 1000L }
}
