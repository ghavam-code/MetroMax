package ir.metromax.online

import android.content.Context
import android.util.Log
import ir.metromax.BuildConfig
import ir.metromax.security.SecretBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    /** A capture retains the original owner across asynchronous writes and later account switches.
     * Resolve the initial preferences on a worker or when a switch seals the old snapshot. */
    @Volatile private var owner = PassengerSnapshot()

    fun captureOwner(): () -> Long? {
        val snapshot = owner
        return { snapshot.resolve { userId ?: if (!prefs.contains(FIRST_GUEST)) 0L else null } }
    }

    private suspend fun persist(editor: android.content.SharedPreferences.Editor) = withContext(Dispatchers.IO) {
        check(editor.commit())
        owner = PassengerSnapshot()
    }

    val firstGuest: Long? get() = prefs.getLong(FIRST_GUEST, 0).takeIf { it > 0 }

    val userId: Long? get() = prefs.getLong(KEY_USER, 0).takeIf { it > 0 }

    /** The token, registering this phone first when there is none; null while the server cannot be reached. */
    suspend fun token(): String? = (tokenResult() as? ServerResult.Ok)?.value

    /** A background upload must never create a new guest or replace a missing session. */
    internal suspend fun existingToken(): String? = lock.withLock {
        prefs.getString(KEY_TOKEN, null)?.let { SecretBox.openStatus(it).plain }
    }

    /** First launch and background sync share one registration and the same sealed token. */
    suspend fun tokenResult(recover: Boolean = false): ServerResult<String> = lock.withLock {
        val sealed = prefs.getString(KEY_TOKEN, null)
        val opened = sealed?.let(SecretBox::openStatus)
        val read = when (opened?.status) {
            null -> TokenRetain.Read.ABSENT
            SecretBox.Status.READY -> TokenRetain.Read.READY
            SecretBox.Status.TEMPORARY -> TokenRetain.Read.TEMPORARY
            SecretBox.Status.LOST -> TokenRetain.Read.LOST
        }
        when (TokenRetain.next(read, recover)) {
            TokenRetain.Next.USE -> return@withLock ServerResult.Ok(opened!!.plain!!)
            TokenRetain.Next.WAIT, TokenRetain.Next.HOLD ->
                return@withLock ServerResult.Failed(0, if (read == TokenRetain.Read.TEMPORARY) "keystore" else "token_unreadable")
            TokenRetain.Next.REGISTER -> Unit
        }
        when (val result = ServerApi.register(deviceId(), BuildConfig.VERSION_CODE, BuildConfig.APPLICATION_ID.removeSuffix(".debug"))) {
            is ServerResult.Ok -> {
                val (id, token) = result.value
                val editor = prefs.edit().putLong(KEY_USER, id).putString(KEY_TOKEN, SecretBox.seal(token))
                if (!prefs.contains(FIRST_GUEST)) editor.putLong(FIRST_GUEST, id)
                captureOwner().invoke()
                persist(editor)
                ServerResult.Ok(token)
            }
            is ServerResult.Failed -> result
            ServerResult.Offline -> ServerResult.Offline
            ServerResult.SessionEnded -> ServerResult.SessionEnded
        }
    }

    /** A late rejection must not clear a newer registration obtained by a concurrent sync. */
    suspend fun forgetRejected(token: String) = lock.withLock {
        val opened = prefs.getString(KEY_TOKEN, null)?.let(SecretBox::openStatus) ?: return@withLock
        if (opened.status == SecretBox.Status.READY && opened.plain == token) sessionEnded()
    }

    /** The server no longer knows this token: forget it (the outbox keeps what was not sent). */
    private suspend fun sessionEnded() {
        reset()
        Log.w(TAG, "the server ended this phone's session")
        captureOwner().invoke()
        val editor = prefs.edit().remove(KEY_TOKEN).remove(KEY_USER)
        if (!prefs.contains(FIRST_GUEST)) editor.putLong(FIRST_GUEST, -1L)
        persist(editor)
    }

    /** Apply responses only to the token which requested them, including delayed sync replies. */
    suspend fun current(token: String, action: suspend () -> Unit): Boolean = lock.withLock {
        val opened = prefs.getString(KEY_TOKEN, null)?.let(SecretBox::openStatus)
        if (opened?.status != SecretBox.Status.READY || opened.plain != token) return@withLock false
        action()
        true
    }

    /** Replace a guest credential only after a successful server-side authentication. */
    suspend fun accept(token: String, id: Long, fresh: String, activate: suspend () -> Unit) =
        current(token) {
            val sealed = SecretBox.seal(fresh)
            if (id != userId) {
                captureOwner().invoke()
                reset()
            }
            persist(prefs.edit().putLong(KEY_USER, id).putString(KEY_TOKEN, sealed))
            activate()
        }

    private companion object {
        const val PREFS = "account"
        const val KEY_TOKEN = "token"
        const val FIRST_GUEST = "first_guest"
        const val KEY_USER = "user_id"
        const val TAG = "AppAccount"
    }
}
