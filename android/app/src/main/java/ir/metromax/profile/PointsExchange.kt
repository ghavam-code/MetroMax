package ir.metromax.profile

/**
 * Points for days of Pro (owner, Nov 2026): every [POINTS_PER_DAY] points buy one day. The rank keeps counting every
 * point ever earned ([Points]); what was exchanged is kept apart ([Profile.pointsSpent]), so exchanging never lowers a
 * rank, and only the points not yet exchanged can be spent.
 */
object PointsExchange {
    const val POINTS_PER_DAY = 1000
    const val DAY_MS = 24 * 3600 * 1000L

    /** Points that can still be exchanged. */
    fun balance(earned: Int, spent: Int): Int = (earned - spent).coerceAtLeast(0)

    /** Whole days the balance buys. */
    fun daysAffordable(earned: Int, spent: Int): Int = balance(earned, spent) / POINTS_PER_DAY

    /** One day of Pro for [POINTS_PER_DAY] points: the profile after, or null when the balance is short. */
    fun exchangeDay(profile: Profile, earned: Int, now: Long): Profile? {
        if (balance(earned, profile.pointsSpent) < POINTS_PER_DAY) return null
        return withProDays(profile, 1, now).copy(pointsSpent = profile.pointsSpent + POINTS_PER_DAY)
    }

    /** [days] more of Pro: from its end when it is running, else from [now]. */
    fun withProDays(profile: Profile, days: Int, now: Long): Profile =
        profile.copy(proUntil = maxOf(profile.proUntil, now) + days * DAY_MS)
}
