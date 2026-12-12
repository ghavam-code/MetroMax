package ir.metromax.schedule

import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import org.junit.Assert.assertEquals
import org.junit.Test

/** The station board's next trains around midnight: yesterday's trains stored past 24:00 count after midnight. */
class StationBoardMidnightTest {
    private val network = MetroNetwork(
        listOf(Line("l", "1", "خط", "L", 0)),
        listOf(Station(1, "a", "a", 35.0, 51.0), Station(2, "b", "b", 35.01, 51.0)),
        listOf(Route("r", "l", "r", "r", listOf(1, 2))),
    )

    // Trains at 23:50, 00:30 (stored as 88 200 s) and 05:30.
    private val timetable = Timetable(
        listOf(
            SchedulePattern(
                1,
                "r",
                "l",
                "weekday",
                listOf(PatternStop(1, 0), PatternStop(2, 120)),
                intArrayOf(1, 2, 3),
                intArrayOf(19_800, 85_800, 88_200)
            )
        )
    )
    private val advisor = ScheduleAdvisor(network, timetable)
    private fun at(nowS: Int) = ServiceDays(DayType.WEEKDAY, DayType.WEEKDAY, DayType.WEEKDAY, nowS)

    @Test
    fun afterMidnightYesterdaysLateTrainIsShown() {
        // 00:10: the 00:30 train of the evening before, as seconds after today's midnight.
        assertEquals(listOf(1_800), advisor.departuresAt(1, at(600)).single().timesS)
    }

    @Test
    fun beforeMidnightTheTrainsPastIt() {
        // 23:40: 23:50 and 00:30 (88 200: past today's midnight).
        assertEquals(listOf(85_800, 88_200), advisor.departuresAt(1, at(85_200)).single().timesS)
    }
}
