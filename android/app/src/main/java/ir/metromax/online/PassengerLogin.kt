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
internal enum class LoginReply { WAIT, DAILY, SESSION, MATCH, DIFFERENT, MISSING, OK, OFFLINE, UNAVAILABLE, INVALID, WRONG, EXPIRED, CONFLICT, LIMIT, REAUTH, WEAK, ENDED }

/** Transient inputs only. Neither credentials nor OTP are written to saved state. */
internal class LoginRequest(val action: LoginAction, val who: String = "", val mobile: String = "", val secret: String = "",
    val purpose: String = "register", val old: String = "", val onWait: (Long) -> Unit = {}, val onMask: (String) -> Unit = {})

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
        val token = when (val registration = account.tokenResult()) {
            is ServerResult.Ok -> registration.value
            is ServerResult.Failed -> return LoginReply.UNAVAILABLE
            ServerResult.SessionEnded -> return LoginReply.ENDED
            ServerResult.Offline -> return LoginReply.OFFLINE
        }
        val device = container.settings.deviceId()
        val function = when (action) {
            LoginAction.SEND, LoginAction.VERIFY -> "login_flow"
            LoginAction.PASSWORD -> "login_password"
            LoginAction.CHANGE -> "login_change"
            else -> "login_manage"
        }
        val args = buildJsonObject {
            put("p_token", token)
            when (action) {
                LoginAction.SEND, LoginAction.VERIFY -> {
                    put("p_purpose", input.purpose)
                    put("p_national", Validators.normalizeNationalId(input.who))
                    put("p_mobile", Validators.normalizeMobile(input.mobile))
                    if (action == LoginAction.VERIFY) put("p_code", Validators.latin(input.secret))
                }
                LoginAction.CHANGE -> {
                    put("p_device", device)
                    put("p_national", Validators.normalizeNationalId(input.who))
                    put("p_mobile", Validators.normalizeMobile(input.mobile))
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
                    if (action == LoginAction.SET) put("p_password", input.secret)
                }
            }
        }
        val reply = when (val response = ServerApi.call(function, args)) {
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
            "wait" -> LoginReply.WAIT
            "daily" -> LoginReply.DAILY
            "session" -> LoginReply.SESSION
            "password" -> LoginReply.MATCH
            "different" -> {
                input.onMask(reply["masked"]?.jsonPrimitive?.content.orEmpty())
                LoginReply.DIFFERENT
            }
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
            LoginAction.VERIFY, LoginAction.PASSWORD -> {
                val id = reply.getValue("user_id").jsonPrimitive.long
                val fresh = reply.getValue("token").jsonPrimitive.content
                if (id <= 0 || fresh.isBlank()) return LoginReply.UNAVAILABLE
                if (!account.accept(token, id, fresh) {
                        container.profile.update { it.withServerKyc(1) }
                    }) return LoginReply.ENDED
                SyncWorker.soon(app)
                container.appScope.launch(Dispatchers.IO) { refreshSubscription(fresh, id) }
            }
            else -> Unit
        }
        return LoginReply.OK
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
        const val RECHECK_MS = 60_000L
    }
}
