package ir.metromax.ui.trip

import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.PlannedStop
import ir.metromax.schedule.JourneyEta
import ir.metromax.schedule.TehranClock
import ir.metromax.util.format.persianDigits

/** One ride on one line: [stops] starts at the boarding station. */
data class JourneyLeg(
    val line: Line,
    val stops: List<PlannedStop>,
    val towardsId: Int?,
    val departS: Int,
    val arriveS: Int
) {
    // A leg always has its boarding stop; the guards only keep a malformed plan from crashing the screen.
    val board: Int get() = stops.firstOrNull()?.stationId ?: -1
    val alight: Int get() = stops.lastOrNull()?.stationId ?: -1
}

/** Where to get off, and the next boarding stop when a walk separates the two rides. */
internal fun transferStops(from: JourneyLeg, to: JourneyLeg): Pair<Int, Int?> =
    from.alight to to.board.takeIf { it != from.alight }

/** The plan cut into legs with expected times: from the timetable when known, else typical hops. */
data class JourneyTimes(val legs: List<JourneyLeg>, val nowS: Int) {
    val arriveS: Int get() = legs.lastOrNull()?.arriveS ?: nowS
    val minutesLeft: Int get() = ((arriveS - nowS + 59) / 60).coerceAtLeast(0)
    val stops: Int get() = legs.sumOf { it.stops.size - 1 }
    val transfers: Int get() = (legs.size - 1).coerceAtLeast(0)

    /** Expected time at [index] of a leg's stops (straight line between its depart and arrive). */
    fun timeAt(leg: JourneyLeg, index: Int): Int =
        if (leg.stops.size <= 1) leg.departS else leg.departS + (leg.arriveS - leg.departS) * index / (leg.stops.size - 1)

    companion object {
        /** Measured on the rides: about 2 min 15 s from station to station, stops included. */
        const val HOP_S = 135

        /** Walking between platforms, and an average wait for the next train. */
        const val TRANSFER_WALK_S = 180
        const val TYPICAL_WAIT_S = 180

        /** Uses planned ride and walk durations without simulating a passenger position. */
        fun fromWay(
            network: MetroNetwork,
            way: ir.metromax.planner.PlannedWay,
            nowS: Int
        ): JourneyTimes {
            var time = nowS
            val rides = way.legs.mapNotNull { leg ->
                val start = time
                time += leg.seconds
                if (leg !is ir.metromax.planner.Leg.Ride || leg.stops < 1) return@mapNotNull null
                val line = network.lineById[leg.lineId] ?: return@mapNotNull null
                val stops = leg.stations.mapIndexed { index, id ->
                    PlannedStop(id, leg.lineId.takeIf { index > 0 }, false)
                }
                val route = network.routes.firstOrNull {
                    it.lineId == leg.lineId && it.stationIds.zipWithNext()
                        .contains(leg.stations[0] to leg.stations[1])
                }
                JourneyLeg(line, stops, route?.stopIds?.lastOrNull(), start + leg.waitSeconds, time)
            }
            return JourneyTimes(rides, nowS)
        }

        fun of(
            network: MetroNetwork,
            plan: List<PlannedStop>,
            eta: JourneyEta?,
            nowS: Int
        ): JourneyTimes {
            val legs = mutableListOf<JourneyLeg>()
            var start = 0
            var t = nowS
            var legIndex = 0
            for (i in 1..plan.lastIndex) {
                val line = plan[i].lineId ?: continue
                val endHere = i == plan.lastIndex || plan[i + 1].lineId != line
                if (!endHere) continue
                val stops = plan.subList(start, i + 1)
                val l = network.lineById[line] ?: continue
                val route = network.routes.firstOrNull { r ->
                    r.lineId == line && r.stationIds.indexOf(stops.first().stationId)
                        .let { a -> a >= 0 && r.stationIds.indexOf(stops.last().stationId) > a }
                }
                val sched = eta?.legs?.getOrNull(legIndex)
                if (legIndex > 0) t += TRANSFER_WALK_S
                val depart = sched?.departS ?: if (legIndex > 0) t + TYPICAL_WAIT_S else t
                val arrive =
                    sched?.arriveS?.takeIf { it >= depart } ?: (depart + (stops.size - 1) * HOP_S)
                legs += JourneyLeg(
                    l,
                    stops,
                    route?.stopIds?.lastOrNull(),
                    maxOf(depart, nowS),
                    maxOf(arrive, nowS)
                )
                t = maxOf(arrive, nowS)
                start = i
                legIndex++
            }
            return JourneyTimes(legs, nowS)
        }
    }
}

internal fun hhmm(s: Int) = persianDigits(TehranClock.hhmm(s))
