package ir.metromax.profile

import android.content.Context
import ir.metromax.R
import ir.metromax.inbox.InboxCenter
import ir.metromax.inbox.InboxKind
import ir.metromax.util.format.persianDigits

/**
 * What the person who invited gets (owner, Nov 2026). Someone signs up with their personal link and buys Pro: the
 * inviter gets [GIFT_DAYS] days of Pro, [POINTS] points, and a message in the notification section. A person who only signed up (no Pro yet) is announced, with no reward.
 *
 * The events come from the server (who signed up, who bought). Until it exists they are fed in by hand, on an admin
 * phone (the development tool of the admin screen), through the same two functions the server will call.
 */
class InviteRewards(
    private val context: Context,
    private val inbox: InboxCenter,
    private val profiles: ProfileRepository,
) {
    /** A person signed up with the inviter's link: only a message. */
    suspend fun onInviteeJoined(inviteeLabel: String, eventId: String) {
        val strings = ir.metromax.data.settings.AppLocale.localized(context)
        inbox.add(
            "join:$eventId", InboxKind.INVITE_JOINED,
            strings.getString(R.string.inbox_joined_title),
            strings.getString(R.string.inbox_joined_text, inviteeLabel),
        )
    }

    /** That person bought Pro: once per event, the discount, the points and the message. */
    suspend fun onInviteeBoughtPro(inviteeLabel: String, eventId: String) {
        val strings = ir.metromax.data.settings.AppLocale.localized(context)
        val first = inbox.add(
            "buy:$eventId", InboxKind.INVITE_PURCHASED,
            strings.getString(R.string.inbox_bought_title),
            strings.getString(
                R.string.inbox_bought_text,
                inviteeLabel,
                persianDigits(GIFT_DAYS),
                persianDigits(POINTS)
            ),
        )
        // The reward is given only the first time this event is seen (a repeated push changes nothing).
        if (first) profiles.update {
            PointsExchange.withProDays(it, GIFT_DAYS, System.currentTimeMillis())
                .copy(missionPoints = it.missionPoints + POINTS)
        }
    }

    companion object {
        const val GIFT_DAYS = 7
        const val POINTS = 500
    }
}
