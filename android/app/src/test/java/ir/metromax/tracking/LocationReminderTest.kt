package ir.metromax.tracking

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationReminderTest {
    @Test
    fun nothing_while_location_is_on() {
        val r = LocationReminder()
        for (t in 0..60_000 step 3_000) assertFalse(r.onScan(true, t.toLong()))
    }

    @Test
    fun the_first_notice_comes_five_seconds_after_it_went_off() {
        val r = LocationReminder()
        assertFalse(r.onScan(false, 10_000))      // just went off
        assertFalse(r.onScan(false, 13_000))      // 3 s
        assertTrue(r.onScan(false, 16_000))       // 6 s: past the grace
    }

    @Test
    fun it_repeats_every_thirty_seconds_and_not_between() {
        val r = LocationReminder()
        r.onScan(false, 0)
        assertTrue(r.onScan(false, 6_000))
        assertFalse(r.onScan(false, 20_000))
        assertFalse(r.onScan(false, 35_000))       // 29 s after the last
        assertTrue(r.onScan(false, 36_000))        // 30 s after the last
    }

    @Test
    fun turning_it_on_resets_everything() {
        val r = LocationReminder()
        r.onScan(false, 0); r.onScan(false, 6_000)
        assertFalse(r.onScan(true, 7_000))
        assertFalse(r.onScan(false, 8_000))        // off again: a new grace starts
        assertTrue(r.onScan(false, 14_000))
    }

    @Test
    fun a_slip_of_the_thumb_inside_the_grace_never_notifies() {
        val r = LocationReminder()
        assertFalse(r.onScan(false, 1_000))
        assertFalse(r.onScan(false, 4_000))
        assertFalse(r.onScan(true, 5_000))
    }
}
