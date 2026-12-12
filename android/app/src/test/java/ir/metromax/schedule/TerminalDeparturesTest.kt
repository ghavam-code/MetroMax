package ir.metromax.schedule

import org.junit.Assert.assertEquals
import org.junit.Test

class TerminalDeparturesTest {

    @Test
    fun the_countdown_has_the_owners_format() {
        assertEquals("15:00", TerminalDepartures.format(15 * 60))
        assertEquals("01:15:00", TerminalDepartures.format(75 * 60))
        assertEquals("00:15", TerminalDepartures.format(15))
        assertEquals("00:00", TerminalDepartures.format(0))
        assertEquals("00:00", TerminalDepartures.format(-5))
        assertEquals("59:59", TerminalDepartures.format(3599))
        assertEquals("01:00:00", TerminalDepartures.format(3600))
        assertEquals("10:00:01", TerminalDepartures.format(36001))
    }

    private fun pattern(
        id: Int,
        route: String,
        first: Int,
        starts: IntArray,
        day: String = "weekday",
        via: List<Int> = emptyList()
    ) =
        SchedulePattern(
            id, route, "tehran-5", day,
            (listOf(first) + via + 99).mapIndexed { i, s -> PatternStop(s, i * 150) },
            IntArray(starts.size) { it + 1 }, starts
        )

    private fun weekday(nowS: Int) =
        ServiceDays(DayType.WEEKDAY, DayType.WEEKDAY, DayType.WEEKDAY, nowS)

    @Test
    fun the_next_train_leaves_thirty_seconds_after_its_published_time() {
        val t = Timetable(listOf(pattern(1, "a", 3, intArrayOf(36_000, 36_600))))
        val next = TerminalDepartures.next(t, weekday(35_000)).single()
        assertEquals(3, next.stationId)
        assertEquals(36_030, next.departS)
        // standing at the terminus (published time passed, not left yet): still the next one
        assertEquals(36_030, TerminalDepartures.next(t, weekday(36_020)).single().departS)
        assertEquals(36_630, TerminalDepartures.next(t, weekday(36_031)).single().departS)
    }

    @Test
    fun each_direction_gets_its_earliest_train_across_its_patterns() {
        val t = Timetable(
            listOf(
                pattern(1, "a", 3, intArrayOf(40_000)),
                pattern(
                    2,
                    "a",
                    3,
                    intArrayOf(39_000)
                ),          // an express on the same direction leaves first
                pattern(3, "b", 13, intArrayOf(38_000)),
                pattern(4, "b", 13, intArrayOf(30_000), day = "friday"),
            )
        )
        val next = TerminalDepartures.next(t, weekday(37_000)).associateBy { it.routeId }
        assertEquals(39_030, next.getValue("a").departS)
        assertEquals(38_030, next.getValue("b").departS)
        assertEquals(99, next.getValue("a").towardStationId)
    }

    @Test
    fun after_the_last_train_the_clock_counts_down_to_the_next_mornings_first() {
        val t = Timetable(
            listOf(
                pattern(1, "a", 3, intArrayOf(19_800, 80_000)),
                pattern(2, "a", 3, intArrayOf(21_600), day = "friday"),
            )
        )
        // 23:00 on a Thursday-like weekday followed by a Friday: Friday's first train, as seconds after today's midnight.
        val n = TerminalDepartures.next(
            t,
            ServiceDays(DayType.WEEKDAY, DayType.WEEKDAY, DayType.FRIDAY, 82_800)
        ).single()
        assertEquals(86_400 + 21_600 + 30, n.departS)
        assertEquals("07:00:30", TerminalDepartures.format(n.departS - 82_800))
    }

    @Test
    fun trains_stored_past_midnight_count_after_midnight() {
        // A 00:30 and a 03:50 train of the evening before (stored as 88 200 and 100 200 s), then 05:30 today.
        val t = Timetable(listOf(pattern(1, "a", 3, intArrayOf(19_800, 88_200, 100_200))))
        assertEquals(
            1_830,
            TerminalDepartures.next(t, weekday(600)).single().departS
        )        // 00:10 -> 00:30:30
        assertEquals(
            13_830,
            TerminalDepartures.next(t, weekday(2_000)).single().departS
        )     // 00:33 -> 03:50:30
        assertEquals(
            19_830,
            TerminalDepartures.next(t, weekday(14_000)).single().departS
        )    // 03:53 -> 05:30:30 today
        // Late in the evening the train past midnight is still today's next one.
        assertEquals(88_230, TerminalDepartures.next(t, weekday(86_000)).single().departS)
    }

    @Test
    fun a_station_some_trains_start_from_midway_has_its_own_clock_until_its_last_train_left() {
        // Line 4 towards Kolahdooz: the first train of the day from Azadi (5), the others from Allameh Ja'fari (8).
        val t = Timetable(
            listOf(
                pattern(1, "to-kolahdooz", 8, intArrayOf(19_800, 20_400, 21_000), via = listOf(5)),
                pattern(2, "to-kolahdooz", 5, intArrayOf(19_800)),
            )
        )
        val early = TerminalDepartures.next(t, weekday(19_000)).map { it.stationId }.toSet()
        assertEquals(setOf(5, 8), early)
        val later = TerminalDepartures.next(t, weekday(19_900)).map { it.stationId }.toSet()
        assertEquals(setOf(8), later)
        // After the last train only the line's end counts down to the morning; Azadi waits for its own train.
        assertEquals(
            setOf(8),
            TerminalDepartures.next(t, weekday(80_000)).map { it.stationId }.toSet()
        )
    }
}
