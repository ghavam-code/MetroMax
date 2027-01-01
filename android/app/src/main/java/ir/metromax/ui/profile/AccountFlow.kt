package ir.metromax.ui.profile

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.*
import ir.metromax.online.*
import ir.metromax.profile.Validators
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/** The open step only: purpose, confirmed number and operation ids. Never a password, code or grant. */
internal interface AccountDraft {
    fun read(): String?
    fun write(text: String?)
}

internal class PreferenceDraft(private val prefs: SharedPreferences) : AccountDraft {
    override fun read() = prefs.getString(KEY, null)?.let(ir.metromax.security.SecretBox::open)
    override fun write(text: String?) {
        prefs.edit().apply {
            if (text == null) remove(KEY) else putString(KEY, ir.metromax.security.SecretBox.seal(text))
        }.apply()
    }
    private companion object { const val KEY = "step" }
}

internal typealias Submit = suspend (LoginRequest) -> LoginReply

/** Keep the open step across navigation and process death. Never store the password, code or grant. */
internal class AccountFlow(
    private val scope: CoroutineScope,
    private val draft: AccountDraft? = null,
    private val bootId: () -> Long = {
        runCatching { (System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 60_000 }.getOrDefault(0L)
    },
    private val pollMs: Long = POLL,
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
    var stage by mutableStateOf("")
    var owner by mutableStateOf("")
    var matchOp by mutableStateOf<String?>(null)
    var sendOp by mutableStateOf<String?>(null)
    var verifyOp by mutableStateOf<String?>(null)
    var setOp by mutableStateOf<String?>(null)
    val replacing get() = entry == Entry.CHANGE
    val setting get() = grant.isNotEmpty() && !replacing
    private var boot = 0L
    private var watch: Job? = null

    init { restore() }

    /** Drop a draft that belongs to another account or guest. */
    fun bind(ownerKey: String) {
        if (owner.isNotEmpty() && owner != ownerKey) {
            stopWatch()
            discard()
        }
        owner = ownerKey
    }

    /** Read account_status until the answer is final. Pending and outages stay open. */
    fun reconcile(receipt: suspend (String) -> ir.metromax.online.StepStatus) {
        val op = when (stage) {
            "match" -> matchOp
            "code" -> sendOp
            "password" -> verifyOp
            "number" -> verifyOp
            "secret" -> setOp
            else -> null
        } ?: return
        if (boot != bootId()) {
            expires = 0
            resend = 0
        }
        stopWatch()
        watch = scope.launch {
            while (isActive) {
                val status = try {
                    receipt(op)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    ir.metromax.online.StepStatus(LoginReply.UNAVAILABLE)
                }
                if (!isActive) return@launch
                if (settle(status)) return@launch
                delay(pollMs)
            }
        }
    }

    private fun settle(status: ir.metromax.online.StepStatus): Boolean {
        if (status.reply == LoginReply.ENDED) {
            result = LoginReply.ENDED
            discard()
            return true
        }
        if (status.pending || status.reply == LoginReply.OFFLINE || status.reply == LoginReply.UNAVAILABLE) return false
        if (status.saved || (stage == "number" && status.reply == LoginReply.OK && status.grant.isEmpty())) {
            saved = true
            discard()
            return true
        }
        var settled = false
        if (status.grant.isNotEmpty()) {
            grant = status.grant
            stage = "password"
            settled = true
        }
        if (status.ttl > 0) {
            val start = elapsed()
            expires = start + status.ttl * SECOND
            resend = start + status.resend * SECOND
            boot = bootId()
            stage = "code"
            settled = true
        }
        if (status.reply == LoginReply.UNKNOWN) {
            result = LoginReply.UNKNOWN
            return true
        }
        if (status.reply != LoginReply.OK) {
            // A terminal receipt must allow a fresh, explicit action with the entered identity.
            val reply = status.reply
            choose(entry)
            result = reply
            return true
        }
        if (settled) remember()
        return settled
    }

    /** Discard proofs on explicit cancellation or switching purpose. */
    fun choose(next: Entry?) {
        stopWatch()
        entry = next
        grant = ""
        expires = 0
        resend = 0
        retry = 0
        saved = false
        result = null
        matchOp = null
        sendOp = null
        verifyOp = null
        setOp = null
        stage = ""
        if (next == null) {
            mobile = ""
            who = ""
        }
        forget()
    }

    /** Logout, a dead session, or a finished step. */
    fun discard() {
        stopWatch()
        entry = null
        grant = ""
        expires = 0
        resend = 0
        retry = 0
        result = null
        matchOp = null
        sendOp = null
        verifyOp = null
        setOp = null
        stage = ""
        mobile = ""
        who = ""
        security = false
        forget()
    }

    /** Serialize submissions across recompositions. Anchor deadlines before the network round trip. */
    fun request(action: LoginAction, secret: String, submit: Submit) {
        val start = elapsed()
        if (busy || start < retry || action == LoginAction.SEND && start < resend) return
        val purpose = entry?.purpose ?: return
        stopWatch()
        result = null
        val needsMatch = replacing && action == LoginAction.SEND && grant.isEmpty()
        val resending = expires != 0L && action == LoginAction.SEND
        if (action == LoginAction.SEND && !resending) {
            if (needsMatch && matchOp == null) matchOp = UUID.randomUUID().toString()
            if (!needsMatch && sendOp == null) sendOp = UUID.randomUUID().toString()
            stage = if (needsMatch) "match" else "code"
            remember()
        }
        if (action == LoginAction.SEND && resending) {
            verifyOp = null
            sendOp = UUID.randomUUID().toString()
            stage = "code"
            remember()
        }
        if (action == LoginAction.VERIFY && verifyOp == null) {
            verifyOp = UUID.randomUUID().toString()
            remember()
        }
        if (action == LoginAction.SET && setOp == null) {
            setOp = UUID.randomUUID().toString()
            stage = "secret"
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
                    if (sendOp == null) sendOp = UUID.randomUUID().toString()
                    stage = "code"
                    remember()
                }
                val input = LoginRequest(action, who, mobile, if (needsMatch) "" else secret, purpose,
                    grant = grant, resending = resending, onWait = wait,
                    operation = when (action) {
                        LoginAction.SEND -> sendOp
                        LoginAction.VERIFY -> verifyOp
                        LoginAction.SET -> setOp
                        else -> null
                    })
                val answer = submit(input)
                if (!isActive || entry?.purpose != purpose) return@launch
                result = answer
                if (action == LoginAction.VERIFY && answer == LoginReply.WRONG) {
                    verifyOp = null
                    remember()
                }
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
                        boot = bootId()
                        stage = "code"
                        matchOp = null
                        remember()
                    }
                    LoginAction.VERIFY -> {
                        expires = 0
                        resend = 0
                        grant = input.permit
                        if (purpose == "change") {
                            saved = true
                            stage = ""
                            verifyOp = null
                            sendOp = null
                            forget()
                        } else {
                            stage = "password"
                            remember()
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

    /** Restore the open step only. A deadline from another boot is not trusted. */
    private fun restore() {
        val parts = draft?.read()?.split('\t') ?: return
        if (parts.size !in 11..12 || parts[0] !in setOf("2", "3")) { forget(); return }
        val next = runCatching { Entry.valueOf(parts[1]) }.getOrNull() ?: return
        val number = Validators.normalizeMobile(parts[2]) ?: return
        entry = next
        mobile = number
        stage = parts[3]
        owner = parts[4]
        matchOp = parts[5].ifBlank { null }
        sendOp = parts[6].ifBlank { null }
        verifyOp = parts[7].ifBlank { null }
        setOp = parts[8].ifBlank { null }
        boot = parts[9].toLongOrNull() ?: 0L
        if (boot == bootId()) {
            val exp = parts[10].substringBefore('/').toLongOrNull() ?: 0L
            val again = parts[10].substringAfter('/', "0").toLongOrNull() ?: 0L
            if (exp > elapsed()) {
                expires = exp
                resend = again
            }
        }
        if (parts[0] == "3") who = parts.getOrNull(11).orEmpty()
    }

    private fun remember() {
        val current = entry ?: return
        val number = Validators.normalizeMobile(mobile) ?: return
        draft?.write(listOf("3", current.name, number, stage, owner,
            matchOp.orEmpty(), sendOp.orEmpty(), verifyOp.orEmpty(), setOp.orEmpty(),
            bootId().toString(), "$expires/$resend", who).joinToString("\t"))
    }

    private fun stopWatch() {
        watch?.cancel()
        watch = null
    }

    private fun forget() { draft?.write(null) }

    private companion object {
        const val SECOND = 1000L
        const val POLL = 2_000L
    }
}
