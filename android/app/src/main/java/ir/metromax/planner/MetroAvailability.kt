package ir.metromax.planner

import ir.metromax.schedule.DayType
import ir.metromax.schedule.Timetable
import ir.metromax.schedule.TehranClock

/** Checks the direction and every connection, including trains from yesterday past midnight. */
enum class MetroAvailability {
    OPEN, CLOSED, UNKNOWN, NO_METRO;

    companion object {
        private const val DAY = 86_400
        private const val TRANSFER_S = 120

        /** Missing timetable coverage cannot establish that a line is closed. */
        fun check(way: PlannedWay, table: Timetable, now: Long, metro: (String) -> Boolean): MetroAvailability {
            val date = TehranClock.at(now).toLocalDate()
            var time = TehranClock.secondOfDay(now)
            var seen = false
            var previousRide = false
            for (leg in way.legs) {
                if (leg !is Leg.Ride || !metro(leg.lineId)) {
                    time += leg.seconds
                    previousRide = leg is Leg.Ride
                    continue
                }
                if (previousRide) time += TRANSFER_S
                previousRide = true
                val firstRide = !seen
                seen = true
                val from = leg.stations.first()
                val to = leg.stations.last()
                var covered = false
                var earliest = Int.MAX_VALUE
                var firstService = Int.MAX_VALUE
                var arrival = 0
                val day = time / DAY
                for (offset in day - 1..day) {
                    val type = DayType.of(date.plusDays(offset.toLong()))
                    for (pattern in table.patternsFor(type)) {
                        if (pattern.lineId != leg.lineId) continue
                        val a = pattern.offsetAt(from) ?: continue
                        val b = pattern.offsetAt(to) ?: continue
                        if (b <= a || pattern.starts.isEmpty()) continue
                        if (offset == day) {
                            covered = true
                            firstService = minOf(firstService, pattern.starts.first() + a + offset * DAY)
                        }
                        val index = pattern.firstAtOrAfter(a, time - offset * DAY)
                        val departure = (pattern.starts.getOrNull(index) ?: continue) + a + offset * DAY
                        if (departure < earliest) {
                            earliest = departure
                            arrival = departure + b - a
                        }
                    }
                }
                if (earliest == Int.MAX_VALUE) return if (covered) CLOSED else UNKNOWN
                // A long scheduled headway during service is not a closure. Before opening, show the bus option.
                if (covered && time < firstService && earliest >= firstService && firstRide)
                    return CLOSED
                time = arrival
            }
            return if (seen) OPEN else NO_METRO
        }
    }
}
