package ir.metromax.schedule

/**
 * The next train leaving each terminus (owner, Nov 2026: a countdown at every terminus while the live trains are
 * shown). A terminus is a station trains of a direction start from: both ends of a line, a branch's end (Parand,
 * Mehrabad, Hashtgerd), and the stations some trains start from midway - line 1 towards Tajrish starts at Kahrizak and
 * at Shahr-e Rey; line 4's first train of some days starts at Azadi. Such a terminus has a clock only while a train is
 * still to leave it today, so Azadi's goes once its one train has left.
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
        val routeId: String, val lineId: String, val stationId: Int, val towardStationId: Int, val departS: Int,
        /** The next train is an express (EXP): the sign says so. */
        val express: Boolean = false,
    )

    /**
     * For every (direction, start station) that still has a train today, its next departure at or after [nowS]. A train
     * standing at its first stop (published time passed, not yet left) is the next one.
     */
    fun next(timetable: Timetable, day: DayType, nowS: Int): List<Next> {
        val best = HashMap<Pair<String, Int>, Next>()
        for (p in timetable.patternsFor(day)) {
            val first = p.stops.first()
            val leave = TrainMovement.departureOffset(first.offsetS)
            val k = p.firstAtOrAfter(leave, nowS)
            if (k >= p.starts.size) continue
            val at = p.starts[k] + leave
            val key = p.routeId to first.stationId
            val known = best[key]
            if (known == null || at < known.departS) best[key] = Next(p.routeId, p.lineId, first.stationId, p.stops[1].stationId, at, p.express)
        }
        return best.values.sortedWith(compareBy({ it.routeId }, { it.stationId }))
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
