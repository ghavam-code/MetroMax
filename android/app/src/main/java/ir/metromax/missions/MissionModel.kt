package ir.metromax.missions

import androidx.annotation.StringRes
import ir.metromax.R
import ir.metromax.profile.Feature
import kotlinx.serialization.Serializable

/**
 * Missions: things to do inside the app that earn points. They are about the app's own features
 * (chat, games, paying with the wallet, helping sellers get listed), never about where the person
 * goes or when - so they cannot depend on anyone's daily or working routine.
 */
enum class MissionKind {
    /** A chat message sent in the room of the ride. */
    CHAT_MESSAGE,

    /** A game round answered right. */
    GAME_RIGHT,

    /** A payment to a shop or a vendor made with the wallet (needs the server). */
    WALLET_PAY,

    /** A seller this user invited got approved by an admin (an admin on this phone today, any phone with the server). */
    SELLER_INVITE_APPROVED,

    /** A shop this user reported (not listed yet) got approved by an admin (same as above). */
    SHOP_REPORT_APPROVED,

    /** A sight at a station that is not in the guide, reported by this user, approved by an admin (same as above). */
    PLACE_REPORT_APPROVED,
}

/** How often a mission starts over: every Tehran day, every week, or never (once). */
enum class Period { DAILY, WEEKLY, ONCE }

data class MissionDef(
    val id: String,
    val kind: MissionKind,
    /** The role needed is the one of this feature (see AccessPolicy), so the graph and the missions agree. */
    val feature: Feature,
    val period: Period,
    /** How many times [kind] must happen within a period. */
    val target: Int,
    val points: Int,
    @StringRes val title: Int,
    @StringRes val text: Int,
    /** Cannot progress before the server exists: shown as "soon", never faked. */
    val needsServer: Boolean = false,
)

object Missions {
    val all: List<MissionDef> = listOf(
        MissionDef(
            "chat_daily",
            MissionKind.CHAT_MESSAGE,
            Feature.MISSION_CHAT,
            Period.DAILY,
            3,
            10,
            R.string.mission_chat_daily,
            R.string.mission_chat_daily_text
        ),
        MissionDef(
            "chat_weekly",
            MissionKind.CHAT_MESSAGE,
            Feature.MISSION_CHAT,
            Period.WEEKLY,
            20,
            40,
            R.string.mission_chat_weekly,
            R.string.mission_chat_weekly_text
        ),
        MissionDef(
            "game_daily",
            MissionKind.GAME_RIGHT,
            Feature.MISSION_GAME,
            Period.DAILY,
            3,
            10,
            R.string.mission_game_daily,
            R.string.mission_game_daily_text
        ),
        MissionDef(
            "game_weekly",
            MissionKind.GAME_RIGHT,
            Feature.MISSION_GAME,
            Period.WEEKLY,
            15,
            40,
            R.string.mission_game_weekly,
            R.string.mission_game_weekly_text
        ),
        MissionDef(
            "wallet_weekly",
            MissionKind.WALLET_PAY,
            Feature.MISSION_WALLET_PAY,
            Period.WEEKLY,
            1,
            30,
            R.string.mission_wallet_weekly,
            R.string.mission_wallet_weekly_text,
            needsServer = true
        ),
        MissionDef(
            "invite_seller",
            MissionKind.SELLER_INVITE_APPROVED,
            Feature.MISSION_INVITE_SELLER,
            Period.ONCE,
            1,
            200,
            R.string.mission_invite_seller,
            R.string.mission_invite_seller_text
        ),
        MissionDef(
            "report_shop",
            MissionKind.SHOP_REPORT_APPROVED,
            Feature.MISSION_REPORT_SHOP,
            Period.ONCE,
            1,
            100,
            R.string.mission_report_shop,
            R.string.mission_report_shop_text
        ),
        MissionDef(
            "report_place",
            MissionKind.PLACE_REPORT_APPROVED,
            Feature.MISSION_REPORT_SHOP,
            Period.ONCE,
            1,
            100,
            R.string.mission_report_place,
            R.string.mission_report_place_text
        ),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }
}

/** Progress of one mission within its current period. */
@Serializable
data class MissionProgress(
    val periodKey: String = "",
    val count: Int = 0,
    val claimed: Boolean = false
)

/** Everything the missions remember (kept in their own small store, apart from the journal). */
@Serializable
data class MissionState(
    val progress: Map<String, MissionProgress> = emptyMap(),
    /** Events already counted (an event is never counted twice); only the latest are kept. */
    val seen: List<String> = emptyList(),
)

/** What the screen shows for one mission. */
data class MissionView(
    val def: MissionDef,
    val count: Int,
    val claimed: Boolean,
    val unlocked: Boolean
) {
    val claimable: Boolean get() = unlocked && !claimed && count >= def.target && !def.needsServer
    val fraction: Float get() = (count.toFloat() / def.target).coerceIn(0f, 1f)
}
