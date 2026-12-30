package ir.metromax.online

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import ir.metromax.AppContainer
import ir.metromax.profile.LoginForm
import ir.metromax.profile.Validators
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*

private const val HTTP_TOO_MANY = 429

internal enum class LoginAction { SEND, VERIFY, PASSWORD, CHANGE, SET, LOGOUT, CHECK }
/** Only starting authentication can request replacement of an unreadable credential. */
internal fun LoginRequest.canRecoverToken(): Boolean =
    action == LoginAction.PASSWORD || (action == LoginAction.SEND && purpose != "change")

internal enum class LoginReply { MONTH, UNKNOWN, WAIT, DAILY, SESSION, MATCH, DIFFERENT, MISSING, OK, OFFLINE, UNAVAILABLE, INVALID, WRONG, EXPIRED, CONFLICT, LIMIT, REAUTH, WEAK, ENDED, RESTORING }

/** Receiving a token alone cannot confirm the profile. Sync retries with the same session. */
internal fun restoreReply(current: Boolean, verified: Boolean): LoginReply = when {
    !current -> LoginReply.ENDED
    verified -> LoginReply.OK
    else -> LoginReply.RESTORING
}

/** What the server still says about one saved operation. Reading it never sends a message. */
internal class StepStatus(
    val reply: LoginReply,
    val ttl: Long = 0,
    val resend: Long = 0,
    val grant: String = "",
    val saved: Boolean = false,
    val pending: Boolean = false,
)

/** Transient inputs only. Neither credentials nor OTP are written to saved state. */
internal class LoginRequest(val action: LoginAction, val who: String = "", val mobile: String = "", val secret: String = "",
    val purpose: String = "register", val old: String = "", val onWait: (Long) -> Unit = {}, val grant: String = "",
    val resending: Boolean = false, operation: String? = null) {
    val operation = operation ?: java.util.UUID.randomUUID().toString()
    var anchor = 0L
    var permit = ""
    var ttl = 0L
    var resend = 0L
}

/** Use the installation token for guest requests and rotate it only on a verified server reply. */
internal class PassengerLogin(private val app: Context, private val container: AppContainer) {
    private val account get() = container.serverAccount

    /** Check from every foreground section, immediately on reconnect and periodically while online. */
    suspend fun monitor() = withContext(Dispatchers.IO) {
        val network = app.getSystemService(ConnectivityManager::class.java)
        val changes = Channel<Unit>(Channel.CONFLATED)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { changes.trySend(Unit) }
        }
        val registered = try {
            network?.registerDefaultNetworkCallback(callback)
            network != null
        } catch (e: RuntimeException) {
            Log.w(TAG, "network callback unavailable", e)
            false
        }
        try {
            while (isActive) {
                val profile = container.profile.profile.first()
                if (profile.verified && submit(LoginRequest(LoginAction.CHECK)) == LoginReply.OK &&
                    !OnlineDatabase.configured && profile.proUntil == 0L) {
                    val id = account.userId
                    val token = account.token()
                    if (id != null && token != null) refreshSubscription(token, id)
                }
                withTimeoutOrNull(RECHECK_MS) { changes.receive() }
            }
        } finally {
            if (registered) network?.unregisterNetworkCallback(callback)
        }
    }

    /** A network error is never evidence of revocation. Ignore replies for an older session. */
    suspend fun submit(input: LoginRequest): LoginReply = withContext(Dispatchers.IO) {
        try {
            exchange(input)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "login failure: ${e.javaClass.simpleName}")
            LoginReply.UNAVAILABLE
        }
    }

    private suspend fun exchange(input: LoginRequest): LoginReply {
        val action = input.action
        val token = when (val registration = account.tokenResult(recover = input.canRecoverToken())) {
            is ServerResult.Ok -> registration.value
            is ServerResult.Failed -> return LoginReply.UNAVAILABLE
            ServerResult.SessionEnded -> return LoginReply.ENDED
            ServerResult.Offline -> return LoginReply.OFFLINE
        }
        val device = container.settings.deviceId()
        val function = when (action) {
            LoginAction.SEND, LoginAction.VERIFY, LoginAction.SET -> "login_flow_v4"
            LoginAction.PASSWORD -> "login_password"
            LoginAction.CHANGE -> "login_change"
            else -> "login_manage"
        }
        val args = buildJsonObject {
            put("p_token", token)
            when (action) {
                LoginAction.SEND, LoginAction.VERIFY, LoginAction.SET -> {
                    put("p_request", input.operation)
                    put("p_resend", input.resending)
                    if (input.grant.isNotEmpty()) put("p_grant", input.grant)
                    if (action == LoginAction.SET || input.purpose == "match") put("p_password", input.secret)
                    put("p_purpose", input.purpose)
                    // Match and change use the national code sealed on the account, not a value typed again.
                    put("p_national", if (input.purpose == "match" || input.purpose == "change") ""
                        else Validators.normalizeNationalId(input.who))
                    put("p_mobile", Validators.normalizeMobile(input.mobile))
                    if (action == LoginAction.VERIFY) put("p_code", Validators.latin(input.secret))
                }
                LoginAction.CHANGE -> {
                    put("p_device", device)
                    // Retain the old RPC signature without requesting either personal identifier.
                    put("p_national", "")
                    put("p_mobile", "")
                    put("p_old", input.old)
                    put("p_password", input.secret)
                }
                LoginAction.PASSWORD -> {
                    put("p_login", LoginForm.identifier(input.who))
                    put("p_password", input.secret)
                }
                else -> {
                    put("p_device", device)
                    put("p_action", action.name.lowercase())
                }
            }
        }
        val initial = ServerApi.call(function, args)
        val reply = when (val response = if (function == "login_flow_v4")
            awaitReceipt(input, token, initial) else initial) {
            ServerResult.SessionEnded -> {
                account.forgetRejected(token)
                return LoginReply.ENDED
            }
            ServerResult.Offline -> return LoginReply.OFFLINE
            is ServerResult.Failed -> return if (response.code == HTTP_TOO_MANY) LoginReply.LIMIT else LoginReply.UNAVAILABLE
            is ServerResult.Ok -> response.value.jsonObject
        }
        reply["seconds"]?.jsonPrimitive?.longOrNull?.let(input.onWait)
        if (reply["ok"]?.jsonPrimitive?.booleanOrNull != true) return when (reply["reason"]?.jsonPrimitive?.content) {
            "unknown" -> LoginReply.UNKNOWN
            "wait" -> LoginReply.WAIT
            "month" -> LoginReply.MONTH
            "daily" -> LoginReply.DAILY
            "session" -> {
                // A member token is not proof that the submitted password or identity matched.
                if (action == LoginAction.PASSWORD) SyncWorker.soon(app)
                LoginReply.SESSION
            }
            "password" -> LoginReply.MATCH
            "different" -> LoginReply.CONFLICT
            "missing" -> LoginReply.MISSING
            "invalid" -> LoginReply.INVALID
            "expired" -> LoginReply.EXPIRED
            "wrong" -> LoginReply.WRONG
            "denied" -> LoginReply.INVALID
            "conflict", "mismatch" -> LoginReply.CONFLICT
            "too_many", "busy" -> LoginReply.LIMIT
            "reauth" -> LoginReply.REAUTH
            "weak" -> LoginReply.WEAK
            else -> LoginReply.UNAVAILABLE
        }
        when (action) {
            LoginAction.LOGOUT -> account.forgetRejected(token)
            LoginAction.SEND -> {
                if (input.purpose == "match") {
                    input.permit = reply["grant"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: return LoginReply.UNAVAILABLE
                    return LoginReply.OK
                }
                input.ttl = reply["ttl"]?.jsonPrimitive?.longOrNull ?: return LoginReply.UNAVAILABLE
                input.resend = reply["resend"]?.jsonPrimitive?.longOrNull ?: return LoginReply.UNAVAILABLE
            }
            LoginAction.VERIFY -> if (input.purpose != "change") {
                input.permit = reply["grant"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return LoginReply.UNAVAILABLE
            }
            LoginAction.SET, LoginAction.PASSWORD -> {
                if (action == LoginAction.SET && input.purpose == "recover") {
                    if (container.profile.profile.first().verified) account.forgetRejected(token)
                    return LoginReply.OK
                }
                val id = reply.getValue("user_id").jsonPrimitive.long
                val fresh = reply.getValue("token").jsonPrimitive.content
                if (id <= 0 || fresh.isBlank()) return LoginReply.UNAVAILABLE
                if (!account.accept(token, id, fresh) {
                        // The login reply carries a token, not a verified pair of identifiers.
                        container.profile.update { it.withServerKyc(0) }
                    }) return LoginReply.ENDED
                SyncWorker.soon(app)
                val restored = ServerApi.call("app_restore", ServerApi.args(fresh))
                if (restored == ServerResult.SessionEnded) {
                    account.forgetRejected(fresh)
                    return LoginReply.ENDED
                }
                val data = (restored as? ServerResult.Ok)?.value?.let { AccountRestore.parse(it.toString()) }
                var verified = false
                val current = account.current(fresh) {
                    if (data != null && data.kycLevel > 0) {
                        container.profile.restore(data.kycLevel, data.mobile, data.nationalCode) { it }
                    }
                    verified = container.profile.profile.first().verified
                }
                if (!current || !verified) return restoreReply(current, verified)
                container.appScope.launch(Dispatchers.IO) { refreshSubscription(fresh, id) }
            }
            else -> Unit
        }
        return LoginReply.OK
    }

    /** Read one saved operation again. Never starts a send or a Shahkar call. */
    suspend fun receipt(operation: String): StepStatus = withContext(Dispatchers.IO) {
        val token = when (val registration = account.tokenResult()) {
            is ServerResult.Ok -> registration.value
            ServerResult.Offline -> return@withContext StepStatus(LoginReply.OFFLINE)
            ServerResult.SessionEnded -> return@withContext StepStatus(LoginReply.ENDED)
            is ServerResult.Failed -> return@withContext StepStatus(LoginReply.UNAVAILABLE)
        }
        when (val response = ServerApi.call("account_status", buildJsonObject {
            put("p_token", token)
            put("p_job", operation)
        })) {
            ServerResult.Offline -> StepStatus(LoginReply.OFFLINE)
            ServerResult.SessionEnded -> {
                account.forgetRejected(token)
                StepStatus(LoginReply.ENDED)
            }
            is ServerResult.Failed -> StepStatus(LoginReply.UNAVAILABLE)
            is ServerResult.Ok -> {
                val body = response.value.jsonObject
                StepStatus(
                    reply = if (body["ok"]?.jsonPrimitive?.booleanOrNull == true) LoginReply.OK else LoginReply.EXPIRED,
                    ttl = body["ttl"]?.jsonPrimitive?.longOrNull ?: 0,
                    resend = body["resend"]?.jsonPrimitive?.longOrNull ?: 0,
                    grant = body["grant"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    saved = body["saved"]?.jsonPrimitive?.booleanOrNull == true,
                    pending = body["job"] != null,
                )
            }
        }
    }

    /** Poll a read-only receipt, never replay a paid operation when the response is lost. */
    private suspend fun awaitReceipt(
        input: LoginRequest, token: String, initial: ServerResult<JsonElement>
    ): ServerResult<JsonElement> {
        val status = buildJsonObject {
            put("p_token", token)
            put("p_job", input.operation)
        }
        var response = initial
        repeat(POLL_LIMIT) {
            val result = response
            if (result is ServerResult.Ok && "job" !in result.value.jsonObject) return result
            if (result is ServerResult.Offline && it > 0) return result
            if (result is ServerResult.Failed && it > 0) return result
            if (result is ServerResult.SessionEnded) return result
            if (result is ServerResult.Failed && result.code < SERVER_ERROR) return result
            if (input.action == LoginAction.SET && input.purpose == "register") return result
            delay(POLL_MS)
            input.anchor = android.os.SystemClock.elapsedRealtime()
            response = ServerApi.call("account_status", status)
        }
        return response
    }

    /** The login screen leaves composition on success. Its coroutine must not own the signed entitlement fetch. */
    private suspend fun refreshSubscription(fresh: String, id: Long) {
        val entitlement = ServerApi.call("app_entitlement", ServerApi.args(fresh))
        val until = (entitlement as? ServerResult.Ok)?.value?.let {
            Entitlement.parse(it.toString())?.verifiedUntil(id, System.currentTimeMillis())
        }
        if (until != null) account.current(fresh) {
            container.profile.update { it.copy(proUntil = until) }
        } else Log.w(TAG, "signed entitlement unavailable")
    }

    private companion object {
        const val TAG = "PassengerLogin"
        const val POLL_LIMIT = 40
        const val POLL_MS = 1500L
        const val SERVER_ERROR = 500
        const val RECHECK_MS = 60_000L
    }
}
