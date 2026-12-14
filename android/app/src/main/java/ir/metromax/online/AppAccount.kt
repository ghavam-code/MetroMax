package ir.metromax.online

import android.content.Context
import android.util.Log
import ir.metromax.BuildConfig
import ir.metromax.security.SecretBox
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * This phone's account on the server: a guest from the first start (docs/DATABASE_DESIGN.md §3). Only the token is
 * kept, sealed with the Keystore ([SecretBox]); the server holds only its hash. When the server says the session has
 * ended (the account signed in on another phone) the token is dropped and a new guest is made on the next sync.
 */
class AppAccount(context: Context, private val reset: suspend () -> Unit = {}, private val deviceId: suspend () -> String) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Mutex()

    val userId: Long? get() = prefs.getLong(KEY_USER, 0).takeIf { it > 0 }

    /** The token, registering this phone first when there is none; null while the server cannot be reached. */
    suspend fun token(): String? = (tokenResult() as? ServerResult.Ok)?.value

    /** First launch and background sync share one registration and the same sealed token. */
    suspend fun tokenResult(): ServerResult<String> = lock.withLock {
        prefs.getString(KEY_TOKEN, null)?.let { sealed ->
            val saved = SecretBox.open(sealed)
            if (saved != null) return@withLock ServerResult.Ok(saved)
            sessionEnded()
        }
        when (val result = ServerApi.register(deviceId(), BuildConfig.VERSION_CODE, BuildConfig.APPLICATION_ID.removeSuffix(".debug"))) {
            is ServerResult.Ok -> {
                val (id, token) = result.value
                prefs.edit().putLong(KEY_USER, id).putString(KEY_TOKEN, SecretBox.seal(token)).apply()
                ServerResult.Ok(token)
            }
            is ServerResult.Failed -> result
            ServerResult.Offline -> ServerResult.Offline
            ServerResult.SessionEnded -> ServerResult.SessionEnded
        }
    }

    /** A late rejection must not clear a newer registration obtained by a concurrent sync. */
    suspend fun forgetRejected(token: String) = lock.withLock {
        if (prefs.getString(KEY_TOKEN, null)?.let(SecretBox::open) == token) sessionEnded()
    }

    /** The server no longer knows this token: forget it (the outbox keeps what was not sent). */
    private suspend fun sessionEnded() {
        reset()
        Log.w(TAG, "the server ended this phone's session")
        prefs.edit().remove(KEY_TOKEN).remove(KEY_USER).apply()
    }

    /** Apply responses only to the token which requested them, including delayed sync replies. */
    suspend fun current(token: String, action: suspend () -> Unit): Boolean = lock.withLock {
        if (prefs.getString(KEY_TOKEN, null)?.let(SecretBox::open) != token) return@withLock false
        action()
        true
    }

    /** Replace a guest credential only after a successful server-side authentication. */
    suspend fun accept(token: String, id: Long, fresh: String, activate: suspend () -> Unit) =
        current(token) {
            val sealed = SecretBox.seal(fresh)
            if (id != userId) reset()
            check(prefs.edit().putLong(KEY_USER, id).putString(KEY_TOKEN, sealed).commit())
            activate()
        }

    private companion object {
        const val PREFS = "account"
        const val KEY_TOKEN = "token"
        const val KEY_USER = "user_id"
        const val TAG = "AppAccount"
    }
}
