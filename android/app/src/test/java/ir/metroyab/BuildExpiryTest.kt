package ir.metroyab

import ir.metroyab.profile.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class BuildExpiryTest {
    @Test
    fun trialEndsFourMonthsAfterTheBuild() {
        val end = Instant.ofEpochMilli(BuildExpiry.EXPIRES_AT_MS).atZone(ZoneOffset.UTC).toLocalDate()
        assertEquals("2027-03-04", end.toString())
        // Today (the build date) is well inside the trial.
        assertTrue(System.currentTimeMillis() < BuildExpiry.EXPIRES_AT_MS)
    }

    @Test
    fun everyoneIsProDuringTheTrial() {
        val free = Profile()
        assertTrue(free.isPro())
        assertEquals(BuildExpiry.EXPIRES_AT_MS, free.proEnd())
        // A longer paid subscription still shows its own end.
        val paid = Profile(proUntil = BuildExpiry.EXPIRES_AT_MS + 1_000)
        assertEquals(BuildExpiry.EXPIRES_AT_MS + 1_000, paid.proEnd())
    }
}
