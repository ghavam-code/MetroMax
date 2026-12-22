package ir.metromax.profile

import android.content.Context
import androidx.core.app.NotificationCompat
import ir.metromax.R
import ir.metromax.data.settings.shownTitle
import ir.metromax.inbox.InboxCenter
import ir.metromax.inbox.InboxKind
import ir.metromax.notify.Notifications
import ir.metromax.util.format.persianDigits

/** What [RankNews.step] decided. */
data class RankStep(val announced: Int, val gained: Rank?)

/** The rule, apart from Android: a rank is news only when it is above the last one told. */
object RankNews {
    /**
     * [announced]: the level told last (-1: never looked). The first look and a ladder made steeper
     * (the level fell) only set the mark, silently.
     */
    fun step(announced: Int, points: Int): RankStep {
        val rank = Ranks.progress(points).rank
        return when {
            announced < 0 || rank.level < announced -> RankStep(rank.level, null)
            rank.level == announced -> RankStep(announced, null)
            else -> RankStep(rank.level, rank)
        }
    }
}

/**
 * A new rank in the champions is told once: a phone notification, a message in the app's inbox, and
 * a celebration the next time the champions screen is opened.
 */
class RankWatch(private val context: Context, private val inbox: InboxCenter) {
    private val prefs = context.getSharedPreferences("rank_watch", Context.MODE_PRIVATE)

    suspend fun onPoints(points: Int): Rank? {
        val step = RankNews.step(prefs.getInt(KEY_ANNOUNCED, -1), points)
        val editor = prefs.edit().putInt(KEY_ANNOUNCED, step.announced)
        val rank = step.gained
        if (rank == null) {
            editor.apply(); return null
        }
        editor.putInt(KEY_CELEBRATE, rank.level).apply()
        val strings = ir.metromax.data.settings.AppLocale.localized(context)
        val title = strings.getString(R.string.rank_up_title)
        val text = strings.getString(
            R.string.rank_up_text,
            rank.shownTitle(),
            persianDigits(rank.level),
            rank.tier.shownTitle()
        )
        inbox.add("rank_${rank.level}", InboxKind.INFO, title, text)
        Notifications.post(
            strings, Notifications.ID_RANK,
            Notifications.builder(
                strings,
                Notifications.CHANNEL_NEWS,
                title,
                text,
                priority = NotificationCompat.PRIORITY_DEFAULT,
                category = null
            )
        )
        return rank
    }

    /** The level waiting for its celebration on the champions screen, or null. */
    fun pendingCelebration(): Int? = prefs.getInt(KEY_CELEBRATE, 0).takeIf { it > 0 }

    fun celebrated() = prefs.edit().remove(KEY_CELEBRATE).apply()

    private companion object {
        const val KEY_ANNOUNCED = "announced"
        const val KEY_CELEBRATE = "celebrate"
    }
}
