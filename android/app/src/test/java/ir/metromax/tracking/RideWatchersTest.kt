package ir.metromax.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideWatchersTest {

    @Test
    fun passedStationNeedsShortHopAndNoSteadyStop() {
        val d = PassDetector()
        assertNull(d.onArrival(1, null, null, 0))            // where tracking started
        assertNull(
            d.onArrival(
                2,
                true,
                1,
                100_000
            )
        )          // first ridden hop: no verdict on the start
        // Station 2 never went steady and 3 came 70 s later: 2 was run through.
        assertEquals(PassDetector.Passed(2, 70), d.onArrival(3, false, 2, 170_000))
        // Steady at 3: a real stop.
        assertNull(d.onArrival(4, true, 3, 230_000))
        // Not steady but a long hop: a slow run, not a pass.
        assertNull(d.onArrival(5, false, 4, 230_000 + 130_000))
    }

    @Test
    fun noPassVerdictOnTheStartStation() {
        val d = PassDetector()
        d.onArrival(1, null, null, 0)
        // 17 Shahrivar, Nov 2026: started on the platform, the train left at once.
        assertNull(d.onArrival(2, false, 1, 45_000))
    }

    @Test
    fun passNeedsTheEnginesPreviousStation() {
        val d = PassDetector()
        d.onArrival(1, null, null, 0)
        d.onArrival(2, true, 1, 90_000)
        assertNull(d.onArrival(3, false, 9, 150_000))
        d.reset()
        assertNull(d.onArrival(4, false, 3, 200_000))
    }

    @Test
    fun leftMetroAfterTwentySilentMinutes() {
        val w = LeftMetroWatchdog()
        assertFalse(w.onScan(0, 1_000))
        assertFalse(w.onScan(0, 1_000 + 19 * 60_000))
        // A metro cell restarts the count.
        assertFalse(w.onScan(2, 1_000 + 19 * 60_000 + 5_000))
        assertFalse(w.onScan(0, 1_000 + 30 * 60_000))
        assertTrue(w.onScan(0, 1_000 + 50 * 60_000))
    }

    @Test
    fun scansSlowDownAfterThreeSilentMinutes() {
        val w = LeftMetroWatchdog()
        val p = ScanPacer()
        val t0 = 1_000L
        w.onScan(0, t0)
        assertEquals(3_000L, p.intervalMs(3_000, w.silentMs(t0 + 2 * 60_000)))
        assertEquals(7_000L, p.intervalMs(3_000, w.silentMs(t0 + 3 * 60_000)))
        // A slower interval of the user's own is kept.
        assertEquals(10_000L, p.intervalMs(10_000, w.silentMs(t0 + 5 * 60_000)))
        // The first metro cell: normal pace at once.
        w.onScan(1, t0 + 5 * 60_000)
        assertEquals(3_000L, p.intervalMs(3_000, w.silentMs(t0 + 5 * 60_000 + 3_000)))
    }

    @Test
    fun stallWarnsOncePerSession() {
        val s = StallWatch()
        assertNull(s.onScan(10_000, 5_000))
        assertNull(s.onScan(15_000, 5_000))
        assertNull(s.onScan(35_000, 5_000))                   // 20 s: at the limit, not over
        assertEquals(StallWatch.Stall(60_000, true), s.onScan(95_000, 5_000))
        assertEquals(StallWatch.Stall(65_000, false), s.onScan(160_000, 5_000))
    }

    @Test
    fun stallLimitFollowsTheScanInterval() {
        val s = StallWatch()
        s.onScan(0, 10_000)
        assertNull(s.onScan(45_000, 10_000))                  // under 5 x 10 s
        assertEquals(55_000L, s.onScan(100_000, 10_000)?.gapMs)
    }

    @Test
    fun changeGatePassesOnlyChanges() {
        val g = ChangeGate<List<Any?>>()
        assertTrue(g.changed(listOf(1, null)))
        assertFalse(g.changed(listOf(1, null)))
        assertTrue(g.changed(listOf(2, null)))
        g.reset()
        assertTrue(g.changed(listOf(2, null)))
    }
}
