package ir.metroyab

import ir.metroyab.profile.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class BuildExpiryTest {
    @Test
    fun everyVersionHasItsOwnEndAtMidnightInTehran() {
        // The day is set per version in app/build.gradle.kts (expiresOn); the build refuses a past one.
        val end = Instant.ofEpochMilli(BuildExpiry.EXPIRES_AT_MS).atZone(java.time.ZoneId.of("Asia/Tehran"))
        assertEquals(0, end.toLocalTime().toSecondOfDay())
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
