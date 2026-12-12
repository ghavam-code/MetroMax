package ir.metromax.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The live map's train: 15 s at every stop, the published minute in the middle of the stop. */
class TrainMovementTest {
    // A at 0, B at 120 s, C at 300 s after the start.
    private val stops = listOf(PatternStop(1, 0), PatternStop(2, 120), PatternStop(3, 300))

    @Test
    fun it_stands_at_the_first_stop_until_published_time_plus_thirty_seconds() {
        assertEquals(TrainMovement.Located(0, 0.0), TrainMovement.locate(stops, 0))
        assertEquals(TrainMovement.Located(0, 0.0), TrainMovement.locate(stops, 30))
        assert(
            TrainMovement.locate(
                stops,
                31
            )!!.fraction > 0.0
        )                         // left A at +30
    }

    @Test
    fun it_arrives_at_published_time_plus_fifteen_and_leaves_at_plus_thirty() {
        // runs from 30 (left A) to 135 (reached B)
        assertEquals(0.5, TrainMovement.locate(stops, 30 + 105 / 2)!!.fraction, 0.01)
        assertEquals(
            TrainMovement.Located(1, 0.0),
            TrainMovement.locate(stops, 135)
        )   // at B (14:12:15)
        assertEquals(
            TrainMovement.Located(1, 0.0),
            TrainMovement.locate(stops, 150)
        )   // still at B (14:12:30)
        assertEquals(
            1,
            TrainMovement.locate(stops, 151)!!.segment
        )                        // left B: on hop B-C
    }

    @Test
    fun it_stands_at_the_last_stop_and_then_leaves_the_map() {
        assertEquals(TrainMovement.Located(1, 1.0), TrainMovement.locate(stops, 315))
        assertEquals(TrainMovement.Located(1, 1.0), TrainMovement.locate(stops, 330))
        assertNull(TrainMovement.locate(stops, 331))
        assertNull(TrainMovement.locate(stops, -1))
    }

    @Test
    fun a_hop_shorter_than_the_stop_still_moves_forward() {
        val tight = listOf(PatternStop(1, 0), PatternStop(2, 10), PatternStop(3, 100))
        var last = -1.0
        for (t in 0..140) {
            val at = TrainMovement.locate(tight, t) ?: break
            val progress = at.segment + at.fraction
            assert(progress >= last) { "went back at $t: $progress < $last" }
            last = progress
        }
    }

    @Test
    fun an_express_train_moves_only_between_its_own_stops() {
        val express = listOf(PatternStop(3, 0), PatternStop(5, 600), PatternStop(12, 1500))
        val p = SchedulePattern(
            9,
            "r",
            "tehran-5",
            "weekday",
            express,
            intArrayOf(1),
            intArrayOf(8 * 3600),
            express = true
        )
        val pos = Timetable(listOf(p)).positionOf(ScheduledTrain(p, 0), 8 * 3600 + 900)!!
        assertEquals(5, pos.fromStation)
        assertEquals(12, pos.toStation)
    }
}
