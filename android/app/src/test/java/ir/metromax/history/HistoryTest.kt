package ir.metromax.history

import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import ir.metromax.schedule.TehranClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class HistoryTest {
    private fun at(year: Int, month: Int, day: Int, hour: Int) =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, TehranClock.zone).toInstant()
            .toEpochMilli()

    private fun ride(start: Long, vararg stations: Int, originId: Int? = null) =
        Ride(stations.mapIndexed { i, s -> Visit(s, start + i * 120_000L) }, originId)

    @Test
    fun the_numbers_add_up_over_rides() {
        // 2026-11-28 is a Saturday.
        val a = ride(at(2026, 11, 28, 8), 1, 2, 3)
        val b = ride(at(2026, 11, 28, 17), 3, 2, 1)
        val c = ride(at(2026, 11, 29, 8), 1, 2, 3)
        val alone = ride(at(2026, 11, 29, 22), 5)
        val s = TravelAnalytics.of(listOf(a, b, c, alone))
        assertEquals(3, s.trips)
        assertEquals(10, s.stationVisits)
        assertEquals(4, s.distinctStations)
        assertEquals(12L, s.minutes)
        assertEquals(3, s.longestRideStations)
        assertEquals(WayCount(1, 3, 2), s.topWays.first())
        assertEquals(StationCount(1, 3), s.topStations.first())
        assertEquals(listOf(2, 1, 0, 0, 0, 0, 0), s.byWeekday)
        assertEquals(listOf(2, 0, 1, 0), s.byDayPart)
    }

    @Test
    fun distance_streak_and_the_trend_follow_the_rides() {
        // 11, 12 and 13 Azar 1405, then a gap.
        val rides = listOf(
            ride(at(2026, 12, 2, 8), 1, 2),
            ride(at(2026, 12, 3, 8), 1, 2),
            ride(at(2026, 12, 4, 8), 2, 9),
            ride(at(2026, 12, 8, 8), 1, 2)
        )
        val s = TravelAnalytics.of(rides) { a, b -> if (a == 1 && b == 2) 1500.0 else null }
        assertEquals(4.5, s.distanceKm, 0.001)
        assertEquals(4, s.activeDays)
        assertEquals(3, s.longestStreakDays)
        assertEquals(2, s.averageStations)
        assertEquals(rides.last(), s.recent.first())

        val now = at(2026, 12, 8, 20)
        val month = TravelAnalytics.trend(rides, Period.MONTH, now)
        assertEquals(17, month.size)
        assertEquals(4, month.sumOf { it.trips })
        assertEquals(9, TravelAnalytics.trend(rides, Period.YEAR, now).size)
        val twelve = TravelAnalytics.trend(rides, Period.ALL, now)
        assertEquals(12, twelve.size)
        assertEquals(1404 to 10, twelve.first().year to twelve.first().month)
        assertEquals(0, TravelAnalytics.previous(rides, Period.MONTH, now)?.size)
        assertEquals(null, TravelAnalytics.previous(rides, Period.ALL, now))
    }

    @Test
    fun the_planned_origin_names_the_way() {
        assertEquals(
            WayCount(9, 3, 1),
            TravelAnalytics.of(listOf(ride(0, 1, 2, 3, originId = 9))).topWays.single()
        )
    }

    @Test
    fun the_periods_follow_the_iranian_calendar() {
        // 1405 began on 2026-03-21; 1 Azar 1405 is 2026-11-22.
        val lastYear = ride(at(2026, 3, 19, 8), 1, 2)
        val spring = ride(at(2026, 3, 22, 8), 1, 2)
        val azar = ride(at(2026, 11, 23, 8), 1, 2)
        val all = listOf(lastYear, spring, azar)
        val now = at(2026, 12, 2, 12)
        assertEquals(listOf(spring, azar), TravelAnalytics.within(all, Period.YEAR, now))
        assertEquals(listOf(azar), TravelAnalytics.within(all, Period.MONTH, now))
        assertEquals(all, TravelAnalytics.within(all, Period.ALL, now))
    }

    @Test
    fun a_line_is_complete_when_every_station_it_stops_at_is_stamped() {
        val line = Line("l1", "1", "خط ۱", "Line 1", 0xFF000000, "متروی تهران")
        val bus = Line("b1", "B1", "تندرو", "BRT", 0xFF000000, Line.BRT_NETWORK)
        val stations = (1..5).map { Station(it, "s$it", "s$it", null, null) }
        val network = MetroNetwork(
            listOf(line, bus), stations,
            // Station 3 is passed without stopping; the branch adds station 4.
            listOf(
                Route("l1:a", "l1", "a", "a", listOf(1, 2, 3), passStationIds = setOf(3)),
                Route("l1:b", "l1", "b", "b", listOf(2, 4)),
                Route("b1:a", "b1", "c", "c", listOf(5, 1)),
            ),
        )
        val partly = StationCollection.of(network, setOf(1, 2, 5)).single()
        assertEquals(listOf(1, 2, 4), partly.stationIds)
        assertEquals(66, partly.percent)
        assertFalse(partly.complete)
        val full = StationCollection.of(network, setOf(1, 2, 4))
        assertTrue(full.single().complete)
        assertEquals(3 to 3, StationCollection.total(full))
    }
}
