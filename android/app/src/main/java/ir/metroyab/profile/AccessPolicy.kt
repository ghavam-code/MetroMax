package ir.metroyab.profile

import ir.metroyab.profile.AccessLevel.NORMAL
import ir.metroyab.profile.AccessLevel.PRO
import ir.metroyab.profile.AccessLevel.PRO_KYC1
import ir.metroyab.profile.AccessLevel.PRO_KYC2
import ir.metroyab.profile.AccessLevel.PRO_KYC3

/**
 * Every section and action that has a minimum role, in one place. This list is the single source of
 * the access graph (tools/gen_access_html.py reads it): change a level here and the graph follows.
 *
 * `Feature(key, group, minimum level)`; the group is the menu group the graph clusters by.
 */
enum class Feature(val group: String, val min: AccessLevel) {
    // ride
    LIVE("RIDE", PRO),               // which station you are at, the origin found by itself
    TRIP("RIDE", NORMAL),            // route planning
    TRIP_TRACKING("RIDE", PRO),      // following the ride: alerts, the alarm, the origin found by itself
    LIVE_TRAINS("RIDE", PRO),

    // city
    GUIDE("CITY", PRO),
    SHOPS("CITY", NORMAL),
    SHOP_DISCOUNT_BADGE("CITY", NORMAL),

    // people
    PROFILE("PEOPLE", NORMAL),
    COMPETITION("PEOPLE", NORMAL),
    INBOX("PEOPLE", NORMAL),
    CHAT_VIEW("PEOPLE", NORMAL),
    CHAT_SEND("PEOPLE", PRO_KYC1),
    GAMES_VIEW("PEOPLE", NORMAL),
    GAMES_PLAY("PEOPLE", PRO_KYC1),
    PRO_AVATARS("PEOPLE", PRO),
    WALLET("PEOPLE", PRO_KYC1),
    WALLET_PAY("PEOPLE", PRO_KYC1),
    INVITE_FRIENDS("PEOPLE", PRO_KYC1),

    // missions
    MISSIONS("MISSIONS", NORMAL),
    MISSION_CHAT("MISSIONS", PRO_KYC1),
    MISSION_GAME("MISSIONS", PRO_KYC1),
    MISSION_WALLET_PAY("MISSIONS", PRO_KYC1),
    MISSION_INVITE_SELLER("MISSIONS", PRO_KYC1),
    MISSION_REPORT_SHOP("MISSIONS", PRO_KYC1),

    // sellers
    REGISTER_VENDOR("SELLERS", PRO_KYC2),
    VENDOR_DISCOUNT("SELLERS", PRO_KYC2),
    REGISTER_SHOP("SELLERS", PRO_KYC3),
    SHOP_DISCOUNT("SELLERS", PRO_KYC3),

    // app
    SURVEY("APP", NORMAL),
    FEEDBACK("APP", NORMAL),
    SETTINGS("APP", NORMAL),
}

object AccessPolicy {
    fun allows(level: AccessLevel, feature: Feature) = level atLeast feature.min
}

/** The role of this profile. */
fun Profile.accessLevel(now: Long = System.currentTimeMillis()): AccessLevel =
    devRole ?: realAccessLevel(now)

/** The role from the facts alone, whatever an admin phone simulates in development. */
fun Profile.realAccessLevel(now: Long = System.currentTimeMillis()): AccessLevel =
    copy(devLevel = "").let { AccessLevel.of(pro = it.isPro(now), verified = it.verified, idCard = it.idCardSubmitted, license = it.licenseSubmitted) }

fun Profile.can(feature: Feature) = AccessPolicy.allows(accessLevel(), feature)
