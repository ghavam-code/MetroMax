package ir.metromax

import ir.metromax.profile.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class BuildExpiryTest {
    @Test
    fun everyVersionHasItsOwnEndAtMidnightInTehran() {
        // The day is set per version in app/build.gradle.kts (expiresOn); the build refuses a past one.
        val end = Instant.ofEpochMilli(BuildExpiry.EXPIRES_AT_MS)
            .atZone(java.time.ZoneId.of("Asia/Tehran"))
        assertEquals(0, end.toLocalTime().toSecondOfDay())
        assertTrue(System.currentTimeMillis() < BuildExpiry.EXPIRES_AT_MS)
    }

    @Test
    fun proComesOnlyFromASubscriptionNotFromTheBuild() {
        // Owner, Dec 2026: no Pro for everybody any more; a first install gets 14 days instead (server and phone).
        assertFalse(Profile().isPro())
        val now = System.currentTimeMillis()
        val trial = Profile(proUntil = now + 14 * 24 * 3600 * 1000L)
        assertTrue(trial.isPro(now))
        assertEquals(trial.proUntil, trial.proEnd())
    }
}
