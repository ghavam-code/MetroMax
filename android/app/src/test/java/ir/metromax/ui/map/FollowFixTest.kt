package ir.metromax.ui.map

import ir.metromax.model.GpsFix
import org.junit.Assert.assertEquals
import org.junit.Test

/** Camera follow: orange under 100 m and at most 15 s, otherwise yellow, otherwise hold. */
class FollowFixTest {
    @Test fun newerValidMarkerDrivesCamera() {
        assertEquals(FollowFix.Target.YELLOW, FollowFix.camera(true, true, true, 10, 11))
        assertEquals(FollowFix.Target.ORANGE, FollowFix.camera(true, true, true, 12, 11))
        assertEquals(FollowFix.Target.YELLOW, FollowFix.camera(true, true, false, 12, 11))
    }

    private val t0 = 20_000_000_000L
    private fun fix(
        accuracy: Float = 30f,
        ageNs: Long = 0L,
        lat: Double = 35.0,
        lon: Double = 51.0,
        stamp: Long = t0,
    ) = GpsFix(0, lat, lon, accuracy, elapsedNanos = stamp).let {
        it to (stamp + ageNs)
    }

    @Test fun ownerBoundaries() {
        val (precise, now0) = fix(accuracy = 99f, ageNs = 0)
        assertEquals(true, FollowFix.remaining(precise, now0) > 0)
        val (at14, now14) = fix(accuracy = 99f, ageNs = 14_000_000_000L)
        assertEquals(true, FollowFix.remaining(at14, now14) > 0)
        val (edgeAge, at15) = fix(accuracy = 99f, ageNs = 15_000_000_000L)
        assertEquals(true, FollowFix.remaining(edgeAge, at15) > 0)
        val (tooWide, nowWide) = fix(accuracy = 100f, ageNs = 5_000_000_000L)
        assertEquals(0L, FollowFix.remaining(tooWide, nowWide))
        val (wider, nowWider) = fix(accuracy = 101f, ageNs = 5_000_000_000L)
        assertEquals(0L, FollowFix.remaining(wider, nowWider))
        val (stale, nowStale) = fix(accuracy = 30f, ageNs = 16_000_000_000L)
        assertEquals(0L, FollowFix.remaining(stale, nowStale))
        val (fresh, nowFresh) = fix(accuracy = 10f, ageNs = 0)
        assertEquals(true, FollowFix.remaining(fresh, nowFresh) > 0)
        assertEquals(0L, FollowFix.remaining(fresh, nowFresh + 16_000_000_000L))
        assertEquals(0L, FollowFix.remaining(fresh.copy(elapsedNanos = nowFresh + 1), nowFresh))
        assertEquals(0L, FollowFix.remaining(fresh.copy(lat = Double.NaN), nowFresh))
        assertEquals(0L, FollowFix.remaining(fresh.copy(lon = Double.POSITIVE_INFINITY), nowFresh))
        assertEquals(0L, FollowFix.remaining(fresh.copy(lat = 0.0, lon = 0.0), nowFresh))
        assertEquals(0L, FollowFix.remaining(fresh.copy(elapsedNanos = null), nowFresh))
        assertEquals(0L, FollowFix.remaining(null, nowFresh))
    }

    @Test fun cameraFallsBackWithoutJumpingToNowhere() {
        assertEquals(FollowFix.Target.ORANGE, FollowFix.camera(orange = true, yellow = true, orangeFresh = true))
        assertEquals(FollowFix.Target.YELLOW, FollowFix.camera(orange = true, yellow = true, orangeFresh = false))
        assertEquals(FollowFix.Target.ORANGE, FollowFix.camera(orange = true, yellow = false, orangeFresh = true))
        assertEquals(FollowFix.Target.HOLD, FollowFix.camera(orange = false, yellow = false, orangeFresh = false))
        assertEquals(FollowFix.Target.YELLOW, FollowFix.camera(orange = false, yellow = true, orangeFresh = false))
    }
}
