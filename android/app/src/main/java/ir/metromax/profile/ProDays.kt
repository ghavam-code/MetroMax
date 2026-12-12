package ir.metromax.profile

/** Whole days of Pro left, counted up (a part of a day is a day); 0 once it has ended. */
object ProDays {
    private const val DAY_MS = 24L * 3600 * 1000

    fun left(proUntil: Long, now: Long): Int =
        if (proUntil <= now) 0 else ((proUntil - now + DAY_MS - 1) / DAY_MS).toInt()
}
