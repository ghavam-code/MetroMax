package ir.metromax.schedule

/**
 * How a BRT line runs, on average (buses have no timetable): [hopS] from one station to the
 * next, stop included, and a bus every [headwayDayS] by day, [headwayNightS] at night.
 * [firstS] / [lastS] bound the service (null = all day).
 */
data class LineTiming(
    val lineId: String,
    val hopS: Int,
    val headwayDayS: Int,
    val headwayNightS: Int,
    val firstS: Int? = null,
    val lastS: Int? = null,
) {
    fun headwayAt(secondOfDay: Int): Int =
        if (secondOfDay % DAY_S in DAY_FROM_S until DAY_UNTIL_S) headwayDayS else headwayNightS

    /** Expected wait for the next bus when arriving at a random moment: half a headway. */
    fun waitAt(secondOfDay: Int): Int = headwayAt(secondOfDay) / 2

    fun runsAt(secondOfDay: Int): Boolean {
        val first = firstS ?: return true
        val last = lastS ?: return true
        val s = secondOfDay % DAY_S
        return if (first <= last) s in first..last else s >= first || s <= last
    }

    companion object {
        const val DAY_S = 86_400
        const val DAY_FROM_S = 6 * 3600
        const val DAY_UNTIL_S = 21 * 3600

        /**
         * The hop time to use on this ride: the line's average, pulled towards what this ride
         * measured ([measured] hop durations, s) - two measured hops weigh as much as the average.
         */
        fun blendedHop(average: Int, measured: List<Int>): Int =
            if (measured.isEmpty()) average else ((average * PRIOR_WEIGHT + measured.sum()) / (PRIOR_WEIGHT + measured.size))

        private const val PRIOR_WEIGHT = 2
    }
}

/** Where the user is on a BRT leg right now, for its ETA. */
data class BrtRide(
    /** On a bus already (left a station on this ride); else waiting at the stop. */
    val onBoard: Boolean,
    /** Hop durations measured on this ride, seconds. */
    val measuredHopsS: List<Int> = emptyList(),
    /** Seconds since the bus left the current station (0 = standing there). */
    val sinceDepartS: Int = 0,
)
