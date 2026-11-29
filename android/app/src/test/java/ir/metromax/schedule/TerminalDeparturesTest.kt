package ir.metromax.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalDeparturesTest {

    @Test fun the_countdown_has_the_owners_format() {
        assertEquals("15:00", TerminalDepartures.format(15 * 60))
        assertEquals("01:15:00", TerminalDepartures.format(75 * 60))
        assertEquals("00:15", TerminalDepartures.format(15))
        assertEquals("00:00", TerminalDepartures.format(0))
        assertEquals("00:00", TerminalDepartures.format(-5))
        assertEquals("59:59", TerminalDepartures.format(3599))
        assertEquals("01:00:00", TerminalDepartures.format(3600))
        assertEquals("10:00:01", TerminalDepartures.format(36001))
    }

    private fun pattern(id: Int, route: String, first: Int, starts: IntArray, day: String = "weekday") =
        SchedulePattern(id, route, "tehran-5", day, listOf(PatternStop(first, 0), PatternStop(99, 300)),
            IntArray(starts.size) { it + 1 }, starts)

    @Test fun the_next_train_leaves_thirty_seconds_after_its_published_time() {
        val t = Timetable(listOf(pattern(1, "a", 3, intArrayOf(36_000, 36_600))))
        val next = TerminalDepartures.next(t, DayType.WEEKDAY, 35_000).single()
        assertEquals(3, next.stationId)
        assertEquals(36_030, next.departS)
        // standing at the terminus (published time passed, not left yet): still the next one
        assertEquals(36_030, TerminalDepartures.next(t, DayType.WEEKDAY, 36_020).single().departS)
        assertEquals(36_630, TerminalDepartures.next(t, DayType.WEEKDAY, 36_031).single().departS)
    }

    @Test fun each_direction_gets_its_earliest_train_across_its_patterns_and_none_after_the_last() {
        val t = Timetable(listOf(
            pattern(1, "a", 3, intArrayOf(40_000)),
            pattern(2, "a", 3, intArrayOf(39_000)),          // an express on the same direction leaves first
            pattern(3, "b", 13, intArrayOf(38_000)),
            pattern(4, "b", 13, intArrayOf(30_000), day = "friday"),
        ))
        val next = TerminalDepartures.next(t, DayType.WEEKDAY, 37_000).associateBy { it.routeId }
        assertEquals(39_030, next.getValue("a").departS)
        assertEquals(38_030, next.getValue("b").departS)
        assertEquals(99, next.getValue("a").towardStationId)
        assertTrue(TerminalDepartures.next(t, DayType.WEEKDAY, 41_000).isEmpty())
    }

    @Test fun a_station_some_trains_start_from_midway_has_its_own_clock_until_its_last_train_left() {
        // Line 4 towards Kolahdooz: the first train of the day from Azadi (5), the others from Allameh Ja'fari (8).
        val t = Timetable(listOf(
            pattern(1, "to-kolahdooz", 8, intArrayOf(19_800, 20_400, 21_000)),
            pattern(2, "to-kolahdooz", 5, intArrayOf(19_800)),
        ))
        val early = TerminalDepartures.next(t, DayType.WEEKDAY, 19_000).map { it.stationId }.toSet()
        assertEquals(setOf(5, 8), early)
        val later = TerminalDepartures.next(t, DayType.WEEKDAY, 19_900).map { it.stationId }.toSet()
        assertEquals(setOf(8), later)
    }
}
