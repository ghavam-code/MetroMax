package ir.metromax.schedule

/**
 * The next train leaving each terminus (owner, Nov 2026: a countdown at every terminus while the live trains are
 * shown). A terminus is a station trains of a direction start from: both ends of a line, a branch's end (Parand,
 * Mehrabad, Hashtgerd), and the stations some trains start from midway - line 1 towards Tajrish starts at Kahrizak and
 * at Shahr-e Rey; line 4's first train of some days starts at Azadi. Such a terminus has a clock only while a train is
 * still to leave it today, so Azadi's goes once its one train has left. After the last train a line's end counts down
 * to the next morning's first; trains running past midnight are counted ([ServiceDays]).
 *
 * Times are those of the live map ([TrainMovement]): a train leaves its first stop at the published time plus two
 * dwells, as it is drawn.
 */
object TerminalDepartures {

    /**
     * The next departure from [stationId] in direction [routeId] ([lineId]) at second-of-day [departS], heading for
     * [towardStationId] (its next stop: which way the train leaves).
     */
    data class Next(
        val routeId: String,
        val lineId: String,
        val stationId: Int,
        val towardStationId: Int,
        val departS: Int,
        /** The next train is an express (EXP): the sign says so. */
        val express: Boolean = false,
    )

    /**
     * For every (direction, start station) its next departure at or after [ServiceDays.nowS], in seconds after today's
     * midnight. A train standing at its first stop (published time passed, not yet left) is the next one. Past
     * midnight yesterday's late trains count (stored past 24:00); once a terminus has nothing left until the morning
     * its clock counts down to tomorrow's first train, at the line's ends only: a station only some trains start from
     * midway (line 4's Azadi) has a clock only while such a train is still to come today.
     */
    fun next(timetable: Timetable, days: ServiceDays): List<Next> {
        val best = HashMap<Pair<String, Int>, Next>()
        fun offer(n: Next) {
            val key = n.routeId to n.stationId
            val known = best[key]
            if (known == null || n.departS < known.departS) best[key] = n
        }

        val day = ServiceDays.DAY_S
        // Yesterday's trains after midnight, then today's.
        departures(timetable, days.yesterday, days.nowS + day, -day).forEach(::offer)
        departures(timetable, days.today, days.nowS, 0).forEach(::offer)
        // Nothing more tonight: tomorrow's first train, at the ends of the lines.
        val midway = midwayStarts(timetable)
        departures(timetable, days.tomorrow, 0, day)
            .filter { (it.routeId to it.stationId) !in best && (it.routeId to it.stationId) !in midway }
            .forEach(::offer)
        return best.values.sortedWith(compareBy({ it.routeId }, { it.stationId }))
    }

    /** Each pattern of [day]'s first train at or after [fromS] from its first stop; times shifted by [shiftS]. */
    private fun departures(
        timetable: Timetable,
        day: DayType,
        fromS: Int,
        shiftS: Int
    ): List<Next> =
        timetable.patternsFor(day).mapNotNull { p ->
            val first = p.stops.first()
            val leave = TrainMovement.departureOffset(first.offsetS)
            val k = p.firstAtOrAfter(leave, fromS)
            if (k >= p.starts.size) null
            else Next(
                p.routeId,
                p.lineId,
                first.stationId,
                p.stops[1].stationId,
                p.starts[k] + leave + shiftS,
                p.express
            )
        }

    /** (direction, station) pairs where some trains start but others of the direction pass through (Azadi on line 4). */
    private fun midwayStarts(timetable: Timetable): Set<Pair<String, Int>> {
        val passed = timetable.patterns.flatMapTo(HashSet()) { p ->
            p.stops.drop(1).map { p.routeId to it.stationId }
        }
        return timetable.patterns.mapTo(HashSet()) { it.routeId to it.stops.first().stationId }
            .filterTo(HashSet()) { it in passed }
    }

    /**
     * A countdown as the owner asked: minutes and seconds always with two digits ("15:00", "00:15"), hours only when
     * there are any ("01:15:00"). Negative values read as zero.
     */
    fun format(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = s % 3600 / 60
        val sec = s % 60
        return if (h > 0) "%02d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }
}
