package ir.metromax.util

import android.content.Context

/**
 * Which optional accesses the app has already offered once. An optional access is asked for one time only (when the
 * person declines it is not asked again), so the answer is kept here, apart from the screens that ask.
 */
class PermissionOffers(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun wasOffered(key: String): Boolean = prefs.getBoolean(key, false)

    fun markOffered(key: String) {
        prefs.edit().putBoolean(key, true).apply()
    }

    private companion object {
        const val PREFS = "permission_offers"
    }
}
