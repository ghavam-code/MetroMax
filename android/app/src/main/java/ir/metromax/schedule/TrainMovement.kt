package ir.metromax.schedule

import ir.metromax.schedule.TrainMovement.MIN_RUN_S


/**
 * How a scheduled train moves on the live map (owner, Nov 2026): at every station it calls at it stands [DWELL_S]
 * seconds. The timetable's minute (14:12) is taken as the middle of the stop: the train arrives at 14:12:15 and leaves
 * at 14:12:30, so a published time T means arrival T + [DWELL_S] and departure T + 2·[DWELL_S]. An express train calls
 * only at the stations of its pattern; the stations it runs through are not stops.
 *
 * Only the drawing uses this; departures, journey times and train matching keep the published times.
 */
object TrainMovement {
    const val DWELL_S = 15

    /** Arrival at the stop with published offset [offsetS] from the train's start. */
    fun arrivalOffset(offsetS: Int): Int = offsetS + DWELL_S

    /** Departure from the stop with published offset [offsetS]. */
    fun departureOffset(offsetS: Int): Int = offsetS + 2 * DWELL_S

    /** Seconds after its start until the train has left the map (it stands at its last stop like at the others). */
    fun visibleFor(stops: List<PatternStop>): Int = departureOffset(stops.last().offsetS)

    /**
     * Where the train is [t] seconds after its published start: standing at a stop (fraction 0, or 1 at the last
     * stop) or between two stops. Null before the start or once it has left its last stop.
     *
     * A hop shorter than the stop leaves the train the hop's own time to run ([MIN_RUN_S] at least), never a jump back.
     */
    fun locate(stops: List<PatternStop>, t: Int): Located? {
        if (stops.size < 2 || t < 0 || t > visibleFor(stops)) return null
        // Standing at the first stop from the start until it leaves.
        if (t <= departureOffset(stops[0].offsetS)) return Located(0, 0.0)
        for (i in 0 until stops.lastIndex) {
            val leave = departureOffset(stops[i].offsetS)
            val reach = maxOf(arrivalOffset(stops[i + 1].offsetS), leave + MIN_RUN_S)
            val nextLeave = maxOf(departureOffset(stops[i + 1].offsetS), reach)
            when {
                t < leave -> return Located(i, 0.0)
                t < reach -> return Located(i, (t - leave).toDouble() / (reach - leave))
                t <= nextLeave -> return if (i + 1 == stops.lastIndex) Located(i, 1.0) else Located(
                    i + 1,
                    0.0
                )
            }
        }
        return Located(stops.lastIndex - 1, 1.0)
    }

    /** On the hop from stop [segment] to the next, [fraction] of the way. */
    data class Located(val segment: Int, val fraction: Double)

    private const val MIN_RUN_S = 5
}
