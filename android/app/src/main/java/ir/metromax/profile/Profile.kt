package ir.metromax.profile

import ir.metromax.BuildExpiry

/*
 * The passenger's profile. Personal data (national code, mobile) stays on the phone until
 * a server exists; identity checks (Shahkar: national code <-> mobile owner), the SMS code
 * and payments all need that server, so they sit behind [AccountService] whose local
 * implementation says so instead of pretending.
 */

data class Profile(
    val firstName: String = "",
    val lastName: String = "",
    val nationalId: String = "",
    val mobile: String = "",
    /** 1..[Avatars.COUNT]; 1 and 2 are free. */
    val avatar: Int = 1,
    val mobileVerified: Boolean = false,
    /** National code matched to the mobile's owner (Shahkar). */
    val identityVerified: Boolean = false,
    /** Pro subscription valid until (epoch ms; 0 = none). */
    val proUntil: Long = 0,
    /** Points won in the train quizzes, and right answers given. */
    val quizPoints: Int = 0,
    val quizCorrect: Int = 0,
    /** Points claimed from finished missions. */
    val missionPoints: Int = 0,
    /** Days of Pro (as a discount at the next purchase) earned by friends invited before Nov 2026 (since then: days of Pro). */
    val inviteCreditDays: Int = 0,
    /** Points exchanged for days of Pro ([PointsExchange]); the rank still counts them. */
    val pointsSpent: Int = 0,
    /** Development only: an admin phone behaves as this role ([AccessLevel] name; "" = its real one), to try what each role sees. */
    val devLevel: String = "",
    /** Invite code of the friend who introduced this user (both get 30 days Pro once confirmed). */
    val referredBy: String = "",
    /** The national card was handed in (access level 2, vendors). The image itself stays in app-private storage. */
    val idCardSubmitted: Boolean = false,
    /** The business licence was handed in too (access level 3, shops). */
    val licenseSubmitted: Boolean = false,
) {
    val displayName: String get() = "$firstName $lastName".trim()
    /** Pro by subscription, or for everybody while the trial build runs ([BuildExpiry]). */
    fun isPro(now: Long = System.currentTimeMillis()) = devRole?.let { it atLeast AccessLevel.PRO } ?: (proUntil > now || BuildExpiry.trialPro())

    /** The simulated role of an admin phone in development, or null. */
    val devRole: AccessLevel? get() = AccessLevel.entries.firstOrNull { it.name == devLevel }

    /** When Pro ends: the later of the subscription and the trial. */
    fun proEnd(): Long = maxOf(proUntil, if (BuildExpiry.trialPro()) BuildExpiry.EXPIRES_AT_MS else 0L)

    /** Mobile confirmed by SMS and national code matched to it: needed for invites, Pro and the wallet. */
    val verified: Boolean get() = devRole?.let { it atLeast AccessLevel.PRO_KYC1 } ?: (mobileVerified && identityVerified)
}
