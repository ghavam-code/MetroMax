package ir.metromax.schedule

import ir.metromax.model.MetroNetwork
import ir.metromax.model.PlannedStop
import kotlin.math.abs

data class ScheduleConfig(
    /** Walking between platforms at an interchange. */
    val transferWalkS: Int = 180,
    /** A matched train may run this late or early at most. */
    val maxDelayS: Int = 15 * 60,
    /** How many recent arrivals are used to identify the train. */
    val maxObservations: Int = 6,
)

/** The scheduled train the user is riding, and how far off schedule it runs. */
data class TrainMatch(
    val train: ScheduledTrain,
    /** observed - scheduled; positive = late. */
    val delayS: Int,
    /** Arrivals the match is based on (boarding station excluded). */
    val observations: Int,
    /** Time to the neighbouring scheduled trains of this route (the line's frequency there). */
    val headwayS: Int = 0,
) {
    /**
     * Whether the train number means anything: a train running about half a headway off
     * schedule sits between two scheduled trains (seen on line 7, Nov 2026). Its delay still
     * predicts its next stops correctly, only the number is unreliable.
     */
    val reliable: Boolean
        get() = headwayS <= 0 || abs(delayS) <= maxOf(
            120,
            (headwayS * 0.35).toInt()
        )
}

/**
 * Identifies the train from the arrival times at the stations after boarding: the time
 * the user reached the first platform says nothing about the train, so it is ignored.
 */
class TrainMatcher(
    private val network: MetroNetwork,
    private val timetable: Timetable,
    private val config: ScheduleConfig = ScheduleConfig(),
) {
    private var routeId: String? = null
    private var lastStation: Int? = null
    private val observed = ArrayDeque<Pair<Int, Int>>()

    var match: TrainMatch? = null
        private set
    private var lastArrivalS: Int? = null

    /** The match, unless no station was reached for a long time (the user probably got off). */
    fun currentMatch(nowS: Int): TrainMatch? =
        match?.takeIf { lastArrivalS?.let { nowS - it <= STALE_AFTER_S } == true }

    fun reset() {
        routeId = null
        lastStation = null
        observed.clear()
        match = null
    }

    /** A station was reached at [nowS] travelling along [route] (null = direction unknown). */
    fun onArrival(stationId: Int, route: String?, nowS: Int, day: DayType): TrainMatch? {
        val previous = lastStation
        lastStation = stationId
        lastArrivalS = nowS
        if (route == null) {
            routeId = null
            observed.clear()
            match = null
            return null
        }
        if (route != routeId) {
            // A new ride (or a new line). If we came here from the previous station along this
            // route, that station was the boarding platform and this is the first real arrival;
            // otherwise this station itself is where the ride starts.
            routeId = route
            observed.clear()
            match = null
            val ids = network.routes.firstOrNull { it.id == route }?.stationIds.orEmpty()
            val from = previous?.let(ids::indexOf) ?: -1
            if (from < 0 || from >= ids.indexOf(stationId)) return null
        }
        observed.addLast(stationId to nowS)
        while (observed.size > config.maxObservations) observed.removeFirst()

        var best: TrainMatch? = null
        var bestScore = Int.MAX_VALUE
        for (dep in timetable.departures(
            stationId,
            day,
            nowS - config.maxDelayS,
            nowS + config.maxDelayS,
            routeId = route
        ) +
                arrivalsHere(stationId, day, nowS, route)) {
            val deltas = observed.mapNotNull { (s, t) -> dep.train.timeAt(s)?.let { t - it } }
            if (deltas.size < observed.size) continue      // this train skips a station we stopped at
            val delay = deltas.sorted()[deltas.size / 2]
            if (abs(delay) > config.maxDelayS) continue
            val spread = deltas.max() - deltas.min()
            val score = abs(delay) + spread
            if (score < bestScore) {
                bestScore = score
                best = TrainMatch(dep.train, delay, observed.size, headwayOf(dep.train))
            }
        }
        match = best
        return best
    }

    private companion object {
        const val STALE_AFTER_S = 15 * 60
    }

    private fun headwayOf(train: ScheduledTrain): Int {
        val starts = train.pattern.starts
        val i = train.index
        val gaps = listOfNotNull(
            starts.getOrNull(i + 1)?.minus(starts[i]),
            starts.getOrNull(i - 1)?.let { starts[i] - it },
        )
        return gaps.minOrNull() ?: 0
    }

    /** Trains that terminate at [stationId] are not "departures" but are still candidates. */
    private fun arrivalsHere(
        stationId: Int,
        day: DayType,
        nowS: Int,
        route: String
    ): List<Departure> =
        timetable.patternsFor(day)
            .filter { it.routeId == route && it.stops.lastOrNull()?.stationId == stationId }
            .flatMap { p ->
                val off = p.stops.last().offsetS
                val from = p.firstAtOrAfter(off, nowS - config.maxDelayS)
                (from until p.starts.size).asSequence()
                    .takeWhile { p.starts[it] + off <= nowS + config.maxDelayS }
                    .map { Departure(ScheduledTrain(p, it), p.starts[it] + off) }.toList()
            }
}

/** One leg of a journey on one line. Times are scheduled (+ the matched delay on the current train). */
data class LegEta(
    val lineId: String,
    val routeId: String?,
    val fromStation: Int,
    val toStation: Int,
    val departS: Int?,
    val arriveS: Int?,
    /** Waiting time on the platform before this leg (transfers and the first leg). */
    val waitS: Int?,
    val train: ScheduledTrain?,
    /** True for the leg the user is already riding. */
    val onBoard: Boolean,
)

data class JourneyEta(val legs: List<LegEta>) {
    val arriveS: Int? get() = legs.lastOrNull()?.arriveS

    /** No more trains today on some leg. */
    val missedLastTrain: Boolean get() = legs.any { it.arriveS == null }
}

/** Departures of one direction at a station. */
data class RouteDepartures(val routeId: String, val lineId: String, val timesS: List<Int>)

/** Everything schedule-related the UI shows at one moment. */
data class ScheduleInfo(
    val dayType: DayType,
    val nowS: Int,
    val train: TrainMatch?,
    /** Next stops of the matched train with their expected times. */
    val nextStops: List<Pair<Int, Int>>,
    val journey: JourneyEta?,
    /** Next trains at the current station, per direction. */
    val departuresHere: List<RouteDepartures>,
)

/** Pure calculations on top of the timetable: journey ETAs and departure boards. */
class ScheduleAdvisor(
    private val network: MetroNetwork,
    private val timetable: Timetable,
    private val config: ScheduleConfig = ScheduleConfig(),
    /** BRT lines: no timetable, an average hop time and headway instead. */
    private val lineTimes: Map<String, LineTiming> = emptyMap(),
) {
    /** Splits a planned path into per-line legs. */
    fun legs(plan: List<PlannedStop>): List<Triple<String, Int, Int>> {
        val out = mutableListOf<Triple<String, Int, Int>>()
        var start = 0
        for (i in 1..plan.lastIndex) {
            val line = plan[i].lineId ?: continue
            val nextLine = plan.getOrNull(i + 1)?.lineId
            if (nextLine != line) {
                out += Triple(line, plan[start].stationId, plan[i].stationId)
                start = i
            }
        }
        return out
    }

    /** The direction of [lineId] that goes from [a] to [b]. */
    fun routeFor(lineId: String, a: Int, b: Int): String? = network.routes
        .filter { it.lineId == lineId }
        .firstOrNull { r ->
            val i = r.stationIds.indexOf(a);
            val j = r.stationIds.indexOf(b); i >= 0 && j > i
        }
        ?.id

    fun journey(
        plan: List<PlannedStop>,
        match: TrainMatch?,
        nowS: Int,
        day: DayType,
        brt: BrtRide? = null
    ): JourneyEta? {
        val legs = legs(plan)
        if (legs.isEmpty()) return null
        val out = mutableListOf<LegEta>()
        var readyAt: Int? = nowS
        for ((index, leg) in legs.withIndex()) {
            val (line, from, to) = leg
            val route = routeFor(line, from, to)
            val ready = readyAt
            if (ready == null || route == null) {
                out += LegEta(line, route, from, to, null, null, null, null, false)
                readyAt = null
                continue
            }
            lineTimes[line]?.let { timing ->
                out += brtLeg(timing, route, from, to, ready, ride = brt?.takeIf { index == 0 })
                readyAt = out.last().arriveS?.plus(config.transferWalkS)
                continue
            }
            val riding =
                index == 0 && match != null && match.train.routeId == route && match.train.timeAt(to) != null
            if (riding) {
                val arrive = match.train.timeAt(to)!! + match.delayS
                out += LegEta(
                    line,
                    route,
                    from,
                    to,
                    null,
                    arrive,
                    null,
                    match.train,
                    onBoard = true
                )
                readyAt = arrive + config.transferWalkS
                continue
            }
            val dep =
                timetable.departures(from, day, ready, routeId = route, mustServe = to, limit = 1)
                    .firstOrNull()
            val arrive = dep?.train?.timeAt(to)
            out += LegEta(
                line,
                route,
                from,
                to,
                dep?.timeS,
                arrive,
                dep?.let { it.timeS - ready },
                dep?.train,
                false
            )
            readyAt = arrive?.plus(config.transferWalkS)
        }
        return JourneyEta(out)
    }

    /**
     * A BRT leg: wait for a bus (half a headway; none when already on board), then one
     * average hop per station - this ride's measured hops pull the average. Null times when
     * no bus runs then (a daytime-only line at night).
     */
    private fun brtLeg(
        t: LineTiming,
        route: String,
        from: Int,
        to: Int,
        readyS: Int,
        ride: BrtRide?
    ): LegEta {
        val ids = network.routes.firstOrNull { it.id == route }?.stationIds.orEmpty()
        val hops = (ids.indexOf(to) - ids.indexOf(from)).coerceAtLeast(1)
        val onBoard = ride?.onBoard == true
        val wait = if (onBoard) 0 else t.waitAt(readyS)
        val depart = readyS + wait
        if (!onBoard && !t.runsAt(depart)) return LegEta(
            t.lineId,
            route,
            from,
            to,
            null,
            null,
            null,
            null,
            false
        )
        val hop = LineTiming.blendedHop(t.hopS, ride?.measuredHopsS.orEmpty())
        // On board between stations: part of the first hop is already behind.
        val behind = if (onBoard) (ride?.sinceDepartS ?: 0).coerceIn(0, hop) else 0
        return LegEta(
            t.lineId, route, from, to, if (onBoard) null else depart, depart + hops * hop - behind,
            if (onBoard) null else wait, null, onBoard
        )
    }

    /** Next [perRoute] trains in every direction calling at [stationId]. */
    fun departuresAt(
        stationId: Int,
        nowS: Int,
        day: DayType,
        perRoute: Int = 2
    ): List<RouteDepartures> =
        group(timetable.departures(stationId, day, nowS, nowS + 2 * 3600), perRoute)

    /** The same for [days]' moment, yesterday's trains still running past midnight included ([ServiceDays]). */
    fun departuresAt(stationId: Int, days: ServiceDays, perRoute: Int = 2): List<RouteDepartures> {
        val day = ServiceDays.DAY_S
        val late = timetable.departures(
            stationId,
            days.yesterday,
            days.nowS + day,
            days.nowS + day + 2 * 3600
        )
            .map { it.copy(timeS = it.timeS - day) }
        val today = timetable.departures(stationId, days.today, days.nowS, days.nowS + 2 * 3600)
        return group((late + today).sortedBy { it.timeS }, perRoute)
    }

    private fun group(departures: List<Departure>, perRoute: Int): List<RouteDepartures> =
        departures.groupBy { it.train.routeId }
            .map { (route, deps) ->
                RouteDepartures(
                    route,
                    deps.first().train.lineId,
                    deps.take(perRoute).map { it.timeS })
            }
            .sortedWith(compareBy({ it.lineId }, { it.timesS.firstOrNull() ?: Int.MAX_VALUE }))

    /** The matched train's next stops with expected times (scheduled + delay). */
    fun nextStops(match: TrainMatch?, currentStation: Int?, count: Int = 3): List<Pair<Int, Int>> {
        val m = match ?: return emptyList()
        val stops = m.train.pattern.stops
        val i = currentStation?.let { m.train.pattern.indexOfStation(it) } ?: return emptyList()
        return stops.drop(i + 1).take(count)
            .map { it.stationId to m.train.startS + it.offsetS + m.delayS }
    }

    fun info(
        plan: List<PlannedStop>?,
        currentStation: Int?,
        match: TrainMatch?,
        nowS: Int,
        day: DayType,
        brt: BrtRide? = null,
    ): ScheduleInfo = ScheduleInfo(
        dayType = day,
        nowS = nowS,
        train = match,
        nextStops = nextStops(match, currentStation),
        journey = plan?.takeIf { it.size > 1 }?.let { journey(it, match, nowS, day, brt) },
        departuresHere = currentStation?.let { departuresAt(it, nowS, day) }.orEmpty(),
    )
}
