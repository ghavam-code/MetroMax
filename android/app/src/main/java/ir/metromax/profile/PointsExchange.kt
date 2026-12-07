package ir.metromax.profile

/**
 * Points for days of Pro (owner, Nov 2026): every [POINTS_PER_DAY] points buy one day. The exchange itself is the
 * server's (function points_to_pro, from the points it confirmed; the rank keeps every point), so the Pro holds
 * everywhere; this keeps the rate and how days are added.
 */
object PointsExchange {
    const val POINTS_PER_DAY = 1000
    const val DAY_MS = 24 * 3600 * 1000L

    /** [days] more of Pro: from its end when it is running, else from [now]. */
    fun withProDays(profile: Profile, days: Int, now: Long): Profile =
        profile.copy(proUntil = maxOf(profile.proUntil, now) + days * DAY_MS)
}
