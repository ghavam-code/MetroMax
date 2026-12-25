package ir.metromax.ui.map

import ir.metromax.model.GpsFix
import org.junit.Assert.assertEquals
import org.junit.Test

/** Only a precise orange fix may displace a yellow marker. */
class FollowFixTest {
    @Test fun inclusiveAgeAndExclusiveAccuracy() {
        val fix = GpsFix(0, 35.0, 51.0, 99f, elapsedNanos = 1L)
        assertEquals(1L, FollowFix.remaining(fix, 15_000_000_001L))
        assertEquals(0L, FollowFix.remaining(fix, 15_000_000_002L))
        assertEquals(0L, FollowFix.remaining(fix, 0))
        assertEquals(0L, FollowFix.remaining(null, 1))
        assertEquals(0L, FollowFix.remaining(fix.copy(lat = Double.NaN), 1))
        for (accuracy in listOf(100f, Float.NaN, 0f, -1f)) {
            assertEquals(0L, FollowFix.remaining(fix.copy(accuracyM = accuracy), 1))
        }
        assertEquals(15001L, FollowFix.remaining(fix.copy(elapsedNanos = 20_000_000_000L), 20_000_000_000L))
    }
}
