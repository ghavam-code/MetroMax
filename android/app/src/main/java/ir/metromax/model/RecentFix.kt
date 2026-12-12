package ir.metromax.model

/** When a position of the phone is good enough to show, or to start a trip from. */
object RecentFix {
    const val MAX_AGE_MS = 120_000L
    const val MAX_ACCURACY_M = 150f

    fun isUsable(fix: GpsFix?, now: Long): Boolean =
        fix != null && now - fix.timeMillis <= MAX_AGE_MS && fix.accuracyM <= MAX_ACCURACY_M

    private const val ORIGIN_ACCURACY_M = 200f

    /** A fresh in-city position with strictly sub-200-metre accuracy can seed route planning. */
    fun usableOrigin(fix: GpsFix?, map: CityMap, now: Long): Boolean =
        fix != null && now - fix.timeMillis in 0..MAX_AGE_MS &&
                fix.accuracyM >= 0f && fix.accuracyM < ORIGIN_ACCURACY_M &&
                fix.lat in map.south..map.north && fix.lon in map.west..map.east

    /** Usable and inside the chosen city's map: elsewhere it is no start for a trip there. */
    fun isUsableIn(fix: GpsFix?, map: CityMap, now: Long): Boolean =
        fix != null && now - fix.timeMillis in 0..MAX_AGE_MS &&
                fix.accuracyM in 0f..MAX_ACCURACY_M &&
                fix.lat in map.south..map.north && fix.lon in map.west..map.east
}
