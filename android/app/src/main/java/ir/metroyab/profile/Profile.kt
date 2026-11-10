package ir.metroyab.profile

import ir.metroyab.BuildExpiry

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
    /** Invite code of the friend who introduced this user (both get 30 days Pro once confirmed). */
    val referredBy: String = "",
) {
    val displayName: String get() = "$firstName $lastName".trim()
    /** Pro by subscription, or for everybody while the trial build runs ([BuildExpiry]). */
    fun isPro(now: Long = System.currentTimeMillis()) = proUntil > now || BuildExpiry.trialPro()

    /** When Pro ends: the later of the subscription and the trial. */
    fun proEnd(): Long = maxOf(proUntil, if (BuildExpiry.trialPro()) BuildExpiry.EXPIRES_AT_MS else 0L)

    /** Mobile confirmed by SMS and national code matched to it: needed for invites, Pro and the wallet. */
    val verified: Boolean get() = mobileVerified && identityVerified
}
