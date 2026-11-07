package ir.metroyab

import android.content.Context

/**
 * This build is a trial: it works until [EXPIRES_AT_MS] (4 March 2027, 00:00 UTC) and gives
 * everyone Pro until then. Afterwards the app only shows an "update" screen.
 *
 * Moving the phone's clock back does not help: the latest time ever seen is kept
 * ([now]), and the later of it and the real clock counts.
 */
object BuildExpiry {
    const val EXPIRES_AT_MS = 1_804_118_400_000L
    private const val PREFS = "build_expiry"
    private const val KEY_LAST_SEEN = "last_seen"

    @Volatile private var lastSeen = 0L

    /** The clock this check trusts: never earlier than any time seen before. Call with a context once, early. */
    fun now(context: Context? = null): Long {
        val real = System.currentTimeMillis()
        val prefs = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (lastSeen == 0L && prefs != null) lastSeen = prefs.getLong(KEY_LAST_SEEN, 0L)
        val trusted = maxOf(real, lastSeen)
        if (trusted > lastSeen) {
            lastSeen = trusted
            prefs?.edit()?.putLong(KEY_LAST_SEEN, trusted)?.apply()
        }
        return trusted
    }

    fun expired(context: Context? = null): Boolean = now(context) >= EXPIRES_AT_MS

    /** During the trial everybody has Pro. */
    fun trialPro(): Boolean = (maxOf(System.currentTimeMillis(), lastSeen)) < EXPIRES_AT_MS
}
