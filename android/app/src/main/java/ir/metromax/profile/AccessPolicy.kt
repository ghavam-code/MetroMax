package ir.metromax.profile

import ir.metromax.profile.Need.KYC1
import ir.metromax.profile.Need.KYC2
import ir.metromax.profile.Need.KYC3
import ir.metromax.profile.Need.NONE
import ir.metromax.profile.Need.PRO
import ir.metromax.profile.Need.PRO_KYC1

/**
 * Every section and action that asks for something, in one place (owner, Dec 2026; docs/DATABASE_DESIGN.md §4).
 * tools/gen_access_html.py reads this list for the access graph: change a need here and the graph follows.
 *
 * `Feature(group, need)`; the group is the menu group the graph clusters by.
 */
enum class Feature(val group: String, val need: Need) {
    // ride
    LIVE("RIDE", PRO),               // which station you are at, the origin found by itself
    TRIP("RIDE", NONE),              // route planning
    TRIP_TRACKING("RIDE", PRO),      // following the ride: alerts, the alarm, the origin found by itself
    LIVE_TRAINS("RIDE", PRO),
    FAVOURITE_TRIPS("RIDE", PRO),
    TRAVEL_ANALYSIS("RIDE", PRO),

    // city
    GUIDE("CITY", NONE),             // the station guide and its stories
    SHOPS("CITY", NONE),
    SHOP_DISCOUNT_BADGE("CITY", NONE),

    // people
    PROFILE("PEOPLE", NONE),
    COMPETITION("PEOPLE", NONE),     // seen by all; only the verified are ranked (the page says so)
    RANKED("PEOPLE", KYC1),          // points, medals and prizes that count in the real competition
    INBOX("PEOPLE", NONE),
    CHAT_VIEW("PEOPLE", NONE),
    CHAT_SEND("PEOPLE", PRO_KYC1),
    GAMES_VIEW("PEOPLE", NONE),
    GAMES_PLAY("PEOPLE", PRO_KYC1),
    PRO_AVATARS("PEOPLE", PRO),
    WALLET("PEOPLE", KYC1),
    WALLET_PAY("PEOPLE", KYC1),
    INVITE_FRIENDS("PEOPLE", KYC1),
    /** Doing verification step 1 (Shahkar) needs Pro; once verified it stays when Pro ends (owner, Dec 2026). */
    VERIFY_IDENTITY("PEOPLE", PRO),

    // missions
    MISSIONS("MISSIONS", NONE),
    MISSION_CHAT("MISSIONS", PRO_KYC1),
    MISSION_GAME("MISSIONS", PRO_KYC1),
    MISSION_WALLET_PAY("MISSIONS", KYC1),
    MISSION_INVITE_SELLER("MISSIONS", KYC1),
    MISSION_REPORT_SHOP("MISSIONS", KYC1),

    // sellers
    REGISTER_VENDOR("SELLERS", KYC2),
    VENDOR_DISCOUNT("SELLERS", KYC2),
    REGISTER_SHOP("SELLERS", KYC3),
    SHOP_DISCOUNT("SELLERS", KYC3),

    // app
    SURVEY("APP", NONE),
    FEEDBACK("APP", NONE),
    SETTINGS("APP", NONE),
}

object AccessPolicy {
    fun allows(access: Access, feature: Feature) = access meets feature.need
}

/** What this profile has (an admin phone may be simulating another access in development). */
fun Profile.access(now: Long = System.currentTimeMillis()): Access = devAccess ?: realAccess(now)

/** What the facts alone give, whatever an admin phone simulates. */
fun Profile.realAccess(now: Long = System.currentTimeMillis()): Access =
    copy(devLevel = "").let { Access.of(pro = it.isPro(now) || openAccess, verified = it.verified, idCard = it.idCardSubmitted, license = it.licenseSubmitted) }

fun Profile.can(feature: Feature) = AccessPolicy.allows(access(), feature)
