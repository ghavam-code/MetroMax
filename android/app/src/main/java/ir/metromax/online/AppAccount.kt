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
class AppAccount(context: Context, private val deviceId: suspend () -> String) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Mutex()

    val userId: Long? get() = prefs.getLong(KEY_USER, 0).takeIf { it > 0 }

    /** The token, registering this phone first when there is none; null while the server cannot be reached. */
    suspend fun token(): String? = lock.withLock {
        prefs.getString(KEY_TOKEN, null)?.let(SecretBox::open)?.let { return@withLock it }
        // The staging API uses the same passenger edition identifier as the public API.
        val edition = if (BuildConfig.BUILD_TYPE == "dev") "ir.metromax" else BuildConfig.APPLICATION_ID
        val (id, token) = ServerApi.register(deviceId(), BuildConfig.VERSION_CODE, edition) ?: return@withLock null
        prefs.edit().putLong(KEY_USER, id).putString(KEY_TOKEN, SecretBox.seal(token)).apply()
        token
    }

    /** The server no longer knows this token: forget it (the outbox keeps what was not sent). */
    fun sessionEnded() {
        Log.w(TAG, "the server ended this phone's session")
        prefs.edit().remove(KEY_TOKEN).remove(KEY_USER).apply()
    }

    private companion object {
        const val PREFS = "account"
        const val KEY_TOKEN = "token"
        const val KEY_USER = "user_id"
        const val TAG = "AppAccount"
    }
}
