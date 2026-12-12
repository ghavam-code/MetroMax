package ir.metromax.online

import org.junit.Assert.*
import org.junit.Test

class SettingsFreshnessTest {
    @Test
    fun reconnectOnlyFetchesWhenDueIncludingAfterClockRollback() {
        val last = 100L
        val hour = SettingsFreshness.FOREGROUND_MS
        assertTrue(SettingsFreshness.due(0, last))
        assertFalse(SettingsFreshness.due(last, last + hour - 1))
        assertTrue(SettingsFreshness.due(last, last + hour))
        assertTrue(SettingsFreshness.due(last, last + 10 * hour))
        assertTrue(SettingsFreshness.due(last, last - 1))
    }
}
