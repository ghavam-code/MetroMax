package ir.metromax.schedule

import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Line 1: A(1) - B(2) - C(3) - D(4)       every 10 min from 06:00, 2 min per hop
 * Line 2: X(10) - C(3) - Y(11)            every 15 min from 06:05, 3 min per hop
 */
class ScheduleTest {
    private val network = MetroNetwork(
        lines = listOf(
            Line("l1", "1", "خط ۱", "Line 1", 0xFFFF0000),
            Line("l2", "2", "خط ۲", "Line 2", 0xFF0000FF)
        ),
        stations = listOf(1, 2, 3, 4, 10, 11).map { Station(it, "S$it", "S$it", null, null) },
        routes = listOf(
            Route("l1a", "l1", "", "", listOf(1, 2, 3, 4)),
            Route("l1b", "l1", "", "", listOf(4, 3, 2, 1)),
            Route("l2a", "l2", "", "", listOf(10, 3, 11)),
        ),
    )

    private fun pattern(
        id: Int,
        route: String,
        line: String,
        stations: List<Int>,
        hop: Int,
        first: Int,
        every: Int,
        n: Int
    ) =
        SchedulePattern(
            id, route, line, "weekday",
            stations.mapIndexed { i, s -> PatternStop(s, i * hop) },
            IntArray(n) { 100 + it }, IntArray(n) { first + it * every },
        )

    private val h6 = 6 * 3600
    private val timetable = Timetable(
        listOf(
            pattern(1, "l1a", "l1", listOf(1, 2, 3, 4), 120, h6, 600, 20),
            pattern(2, "l2a", "l2", listOf(10, 3, 11), 180, h6 + 300, 900, 10),
        )
    )
    private val day = DayType.WEEKDAY

    @Test
    fun iranianWeekDayTypes() {
        assertEquals(DayType.THURSDAY, DayType.of(LocalDate.of(2026, 11, 5)))
        assertEquals(DayType.FRIDAY, DayType.of(LocalDate.of(2026, 11, 6)))
        assertEquals(DayType.WEEKDAY, DayType.of(LocalDate.of(2026, 11, 7)))   // Saturday
    }

    @Test
    fun departuresAreSortedAndRespectTheDestination() {
        // At C after 06:04:10: line 2 at 06:08, line 1 at 06:14, line 2 at 06:23.
        val deps = timetable.departures(3, day, h6 + 250)
        assertEquals(listOf(h6 + 480, h6 + 840, h6 + 1380), deps.take(3).map { it.timeS })
        // From C, only line 2 reaches Y.
        assertTrue(
            timetable.departures(3, day, h6, mustServe = 11).all { it.train.routeId == "l2a" })
        // D is the last stop of l1a: nothing departs from there.
        assertTrue(timetable.departures(4, day, h6).isEmpty())
    }

    @Test
    fun positionsInterpolateBetweenStations() {
        // Trip 0 of l1a: published at B 06:02, at C 06:04. On the map it stands at B 06:02:15-06:02:30 (TrainMovement)
        // and reaches C at 06:04:15, so at 06:03 it is 30 of the 105 seconds from B to C.
        val pos = timetable.positions(day, h6 + 180)
            .single { it.train.routeId == "l1a" && it.train.index == 0 }
        assertEquals(2, pos.fromStation)
        assertEquals(3, pos.toStation)
        assertEquals(30.0 / 105, pos.fraction, 1e-9)
        val standing = timetable.positions(day, h6 + 140)
            .single { it.train.routeId == "l1a" && it.train.index == 0 }
        assertEquals(2, standing.fromStation)
        assertEquals(0.0, standing.fraction, 1e-9)
    }

    @Test
    fun matcherIgnoresBoardingAndFindsTheTrainAndItsDelay() {
        val matcher = TrainMatcher(network, timetable)
        // Waited at A from 06:15; the 06:20 train (trip 2) runs 60 s late.
        assertNull(matcher.onArrival(1, null, h6 + 900, day))
        val m1 = matcher.onArrival(2, "l1a", h6 + 1200 + 120 + 60, day)
        assertNotNull(m1)
        assertEquals(102, m1!!.train.tripNo)
        assertEquals(60, m1.delayS)
        val m2 = matcher.onArrival(3, "l1a", h6 + 1200 + 240 + 70, day)
        assertEquals(102, m2!!.train.tripNo)
        assertEquals(2, m2.observations)
        assertEquals(600, m2.headwayS)
        assertTrue(m2.reliable)
    }

    @Test
    fun journeyWaitsForTheConnectingTrainAfterWalking() {
        val advisor = ScheduleAdvisor(network, timetable)
        val plan = network.plan(1, 11)!!
        assertEquals(listOf(Triple("l1", 1, 3), Triple("l2", 3, 11)), advisor.legs(plan))
        // At A at 06:01 -> train 06:10, at C 06:14, walk 3 min -> 06:17; line 2 calls at C at
        // 06:08, 06:23, ... -> 06:23, arrives Y 06:26.
        val eta = advisor.journey(plan, null, h6 + 60, day)!!
        assertEquals(h6 + 600, eta.legs[0].departS)
        assertEquals(h6 + 1380, eta.legs[1].departS)
        assertEquals(360, eta.legs[1].waitS)
        assertEquals(h6 + 1560, eta.arriveS)
    }

    @Test
    fun journeyUsesTheTrainWeRideWithItsDelay() {
        val advisor = ScheduleAdvisor(network, timetable)
        val matcher = TrainMatcher(network, timetable)
        matcher.onArrival(1, null, h6, day)
        val match = matcher.onArrival(2, "l1a", h6 + 120 + 90, day)!!       // trip 0, 90 s late
        val plan = network.plan(2, 4)!!
        val eta = advisor.journey(plan, match, h6 + 210, day)!!
        assertTrue(eta.legs.single().onBoard)
        assertEquals(h6 + 360 + 90, eta.arriveS)
    }

    @Test
    fun afterTheLastTrainThereIsNoArrival() {
        val advisor = ScheduleAdvisor(network, timetable)
        val eta = advisor.journey(network.plan(1, 4)!!, null, 23 * 3600, day)!!
        assertTrue(eta.missedLastTrain)
        assertNull(eta.arriveS)
    }
}
