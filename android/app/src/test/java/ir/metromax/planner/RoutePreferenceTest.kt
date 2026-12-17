package ir.metromax.planner

import ir.metromax.schedule.*
import org.junit.Assert.*
import org.junit.Test

class RoutePreferenceTest {
    private val bus = PlannedWay(listOf(Leg.Ride("b", listOf(10, 11), 0, 100)))
    private val train = Leg.Ride("m", listOf(1, 2), 0, 100)
    private val now = 1_797_439_581_547L
    private val seconds = TehranClock.secondOfDay(now)

    @Test fun preferenceRespectsTimeWalkingAndManualBusChoice() {
        val metro = PlannedWay(listOf(Leg.Walk("", "", 800, 900), train))
        assertEquals(metro, RoutePreference.choose(bus, metro, false))
        assertEquals(bus, RoutePreference.choose(bus, metro, true))
        for (walk in listOf(Leg.Walk("", "", 801, 800), Leg.Walk("", "", 700, 901))) {
            assertEquals(bus, RoutePreference.choose(bus, PlannedWay(listOf(walk, train)), false))
        }
    }

    private fun pattern(line: String, from: Int, start: Int) = SchedulePattern(
        from, line, line, "any", listOf(PatternStop(from, 0), PatternStop(from + 1, 100)),
        intArrayOf(1, 2), intArrayOf(start - 600, start)
    )

    @Test fun missedLastConnectionAndUnknownDirectionAreDifferent() {
        val table = Timetable(listOf(pattern("m", 1, seconds + 10), pattern("n", 2, seconds + 120)))
        fun status(vararg legs: Leg) = MetroAvailability.check(PlannedWay(legs.toList()), table, now) { it != "b" }
        assertEquals(MetroAvailability.OPEN, status(train))
        assertEquals(MetroAvailability.CLOSED, status(Leg.Walk("", "", 40, 35), train))
        assertEquals(MetroAvailability.CLOSED, status(train, Leg.Ride("n", listOf(2, 3), 0, 100)))
        assertEquals(MetroAvailability.UNKNOWN, status(train.copy(stations = listOf(2, 1))))
        assertEquals(MetroAvailability.NO_METRO, status(bus.rides.first()))
    }
}
