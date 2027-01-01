package ir.metromax.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessTest {
    @Test
    fun every_access_has_a_unique_key_and_a_label() {
        assertEquals(Access.entries.size, Access.entries.map { it.key }.toSet().size)
        assertTrue(Access.entries.all { it.label != 0 })
    }

    @Test
    fun only_location_and_its_switch_are_required_for_tracking() {
        assertEquals(
            setOf(
                Access.LOCATION,
                Access.LOCATION_SWITCH
            ),
            Access.entries.filter { it.essential }.toSet(),
        )
    }
}
