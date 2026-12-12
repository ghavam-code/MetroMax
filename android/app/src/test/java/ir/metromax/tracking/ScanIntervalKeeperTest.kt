package ir.metromax.tracking

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanIntervalKeeperTest {
    @Test
    fun the_first_interval_is_not_reported_as_a_change() {
        val keeper = ScanIntervalKeeper()
        val seen = mutableListOf<Double>()
        keeper.next(3_000, 0) { seen += it }
        assertEquals(emptyList<Double>(), seen)
    }

    @Test
    fun an_unchanged_interval_is_not_reported_again() {
        val keeper = ScanIntervalKeeper()
        val seen = mutableListOf<Double>()
        repeat(5) { keeper.next(3_000, 0) { seen += it } }
        assertEquals(emptyList<Double>(), seen)
    }

    @Test
    fun reset_forgets_the_last_interval() {
        val keeper = ScanIntervalKeeper()
        val seen = mutableListOf<Double>()
        keeper.next(3_000, 0) { seen += it }
        keeper.reset()
        keeper.next(3_000, 0) { seen += it }
        assertEquals(
            emptyList<Double>(),
            seen
        )      // after a reset the next one is a first one again
    }

    @Test
    fun the_start_log_names_every_setup_value() {
        val line = startLogDetail("TRIP", "1.1.34", "42", 400, 3, true, true, false, 36)
        assertEquals(
            "mode=TRIP app=1.1.34 data=42 known_cells=400 interval=3s ask=true battery_exempt=true oem_confirmed=false sdk=36",
            line
        )
    }
}
