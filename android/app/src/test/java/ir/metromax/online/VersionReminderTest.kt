package ir.metromax.online

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionReminderTest {
    @Test fun build168Thresholds() {
        val current = "1.1.164"
        for (minimum in listOf(163, 164, 165)) {
            val settings = BaseSettings(texts = mapOf(
                "min_version_Mandatory" to "001001$minimum", "min_version_Optional" to "001001165"
            ))
            org.junit.Assert.assertEquals(minimum > 164, settings.updateRequired(current))
            assertTrue(VersionReminder.below(current, settings.minimumRunnableVersion))
        }
        assertFalse(VersionReminder.below(current, "001001164"))
    }

    @Test fun releaseThresholdMatrix() {
        val cases = listOf(
            Triple(164, 165, "mandatory"), Triple(163, 164, "optional"),
            Triple(162, 164, "optional"), Triple(163, 163, "none"),
            Triple(160, 162, "none"), Triple(164, 164, "mandatory"), Triple(164, 162, "mandatory")
        )
        for ((required, suggested, expected) in cases) {
            val settings = BaseSettings(texts = mapOf(
                "min_version_Mandatory" to "001001$required", "min_version_Optional" to "001001$suggested"
            ))
            val actual = when {
                settings.updateRequired("1.1.163") -> "mandatory"
                VersionReminder.below("1.1.163", settings.minimumRunnableVersion) -> "optional"
                else -> "none"
            }
            org.junit.Assert.assertEquals(expected, actual)
        }
        assertTrue(VersionReminder.below("1.1.999", "001002000"))
    }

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
