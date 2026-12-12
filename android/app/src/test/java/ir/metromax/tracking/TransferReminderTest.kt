package ir.metromax.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransferReminderTest {
    private val min = 60_000L

    @Test
    fun says_it_once_after_five_minutes_if_still_there() {
        val r = TransferReminder()
        r.arm(94, "line 7", 0)
        assertNull(r.due(94, 4 * min))
        assertEquals(94 to "line 7", r.due(94, 5 * min))
        assertNull(r.due(94, 9 * min))
    }

    @Test
    fun dropped_when_the_person_has_moved_on_or_the_trip_ended() {
        val r = TransferReminder()
        r.arm(94, "x", 0)
        assertNull(r.due(136, 1 * min))     // already at the next station
        assertNull(r.due(94, 6 * min))      // and not said later either
        r.arm(94, "x", 0)
        r.reset()
        assertNull(r.due(94, 6 * min))
    }
}
