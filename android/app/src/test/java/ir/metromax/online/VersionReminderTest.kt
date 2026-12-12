package ir.metromax.online

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionReminderTest {
    @Test
    fun fixedWidthReleaseCodes() {
        org.junit.Assert.assertEquals("001001009", VersionReminder.code("1.1.9"))
        assertTrue(VersionReminder.below("1.1.99", "001001109"))
        assertFalse(VersionReminder.below("1.1.109", "001001109"))
        assertFalse(VersionReminder.below("1.2.0", "001001109"))
        assertFalse(VersionReminder.valid("00100110x"))
    }

    @Test
    fun comparesComponentsNumericallyAndIgnoresMalformedSettings() {
        assertTrue(VersionReminder.below("1.1.99", "1.1.100"))
        assertFalse(VersionReminder.below("1.1.100", "1.1.100"))
        assertFalse(VersionReminder.below("1.2.0", "1.1.100"))
        for (invalid in listOf(null, "", "1.1", "1.a.99", "1.1.-1", "1.1.2.1")) {
            assertFalse(VersionReminder.below("1.1.99", invalid))
        }
    }
}
