package ir.metromax.data.shops

import android.content.Context
import ir.metromax.schedule.TehranClock

/**
 * How many photos may still go out with suggestions today: at most [MAX_PER_DAY] a day (Tehran's day), counted on the
 * phone. Older days are forgotten the first time a new day is written.
 */
class FeedbackPhotoQuota(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun todayKey() = KEY_PREFIX + TehranClock.at(clock()).toLocalDate()

    fun leftToday(): Int = (MAX_PER_DAY - prefs.getInt(todayKey(), 0)).coerceAtLeast(0)

    /** [count] photos went out with a message today. */
    fun recordSent(count: Int) {
        val key = todayKey()
        prefs.edit().clear().putInt(key, prefs.getInt(key, 0) + count).apply()
    }

    companion object {
        const val MAX_PER_DAY = 3

        /** One photo's size limit, bytes. */
        const val MAX_PHOTO_BYTES = 5L * 1024 * 1024
        private const val PREFS = "feedback_photos"
        private const val KEY_PREFIX = "sent_"
    }
}
