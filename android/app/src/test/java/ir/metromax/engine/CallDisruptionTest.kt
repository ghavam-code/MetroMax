package ir.metromax.engine

import ir.metromax.model.CellObservation
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** A phone call on a trip (owner, Dec 2026). */
class CallDisruptionTest {
    private fun cell(rat: Rat, ageMs: Long? = 0L) =
        CellObservation(
            0,
            "432",
            "11",
            rat,
            registered = true,
            areaCode = 1,
            cid = 7L,
            pci = 1,
            arfcn = 1,
            rsrp = -90,
            rsrq = null,
            ageMs = ageMs
        )

    private fun scan(t: Long, vararg cells: CellObservation) =
        RadioSnapshot(t, emptyList(), cells.toList())

    @Test
    fun a_call_off_4g_is_said_once_after_three_scans() {
        val d = CallDisruption()
        assertFalse(d.onScan(true, scan(0, cell(Rat.WCDMA)), 0).warn)
        assertFalse(d.onScan(true, scan(3_000, cell(Rat.WCDMA)), 3_000).warn)
        assertTrue(d.onScan(true, scan(6_000, cell(Rat.GSM)), 6_000).warn)
        // Once per call.
        assertFalse(d.onScan(true, scan(9_000), 9_000).warn)
        // The next call may say it again.
        d.onScan(false, scan(12_000, cell(Rat.LTE)), 12_000)
        repeat(2) {
            assertFalse(
                d.onScan(
                    true,
                    scan(15_000L + it * 3_000, cell(Rat.WCDMA)),
                    15_000L + it * 3_000
                ).warn
            )
        }
        assertTrue(d.onScan(true, scan(21_000, cell(Rat.WCDMA)), 21_000).warn)
    }

    @Test
    fun disrupted_only_while_the_call_keeps_4g_away() {
        val d = CallDisruption()
        repeat(2) {
            d.onScan(
                true,
                scan(it * 3_000L, cell(Rat.WCDMA)),
                it * 3_000L
            ); assertFalse(d.disrupted)
        }
        d.onScan(true, scan(6_000, cell(Rat.WCDMA)), 6_000)
        assertTrue(d.disrupted)
        // Fresh 4G back in the middle of the call: the cells decide again.
        d.onScan(true, scan(9_000, cell(Rat.LTE)), 9_000)
        assertFalse(d.disrupted)
        repeat(3) {
            d.onScan(
                true,
                scan(12_000L + it * 3_000, cell(Rat.WCDMA)),
                12_000L + it * 3_000
            )
        }
        assertTrue(d.disrupted)
        // The call ends: everything as before.
        d.onScan(false, scan(30_000, cell(Rat.WCDMA)), 30_000)
        assertFalse(d.disrupted)
    }

    @Test
    fun a_call_that_keeps_fresh_4g_says_nothing_but_old_4g_counts_as_none() {
        val d = CallDisruption()
        repeat(5) {
            assertFalse(
                d.onScan(
                    true,
                    scan(it * 3_000L, cell(Rat.LTE)),
                    it * 3_000L
                ).warn
            )
        }
        // The modem's memory of 4G from before the call (Android 9-10 lists) is not 4G now.
        val e = CallDisruption()
        repeat(2) { e.onScan(true, scan(it * 3_000L, cell(Rat.LTE, ageMs = 60_000)), it * 3_000L) }
        assertTrue(e.onScan(true, scan(6_000, cell(Rat.LTE, ageMs = 66_000)), 6_000).warn)
    }

    @Test
    fun no_access_or_no_call_says_nothing_and_the_overdue_warning_waits_a_minute_after_a_call() {
        val d = CallDisruption()
        repeat(5) { assertFalse(d.onScan(null, scan(it * 3_000L), it * 3_000L).warn) }
        assertFalse(d.quiet(15_000))
        d.onScan(true, scan(20_000), 20_000)
        assertTrue(d.quiet(20_000))
        d.onScan(false, scan(30_000, cell(Rat.LTE)), 30_000)
        assertTrue(d.quiet(80_000))
        assertFalse(d.quiet(91_000))
    }

    /** The first station heard after a call is past the destination. */
    @Test
    fun a_station_past_the_destination_rings_the_destination() {
        val repo = File(System.getProperty("metromax.repo") ?: "../..")
        assumeTrue(File(repo, "android/app/src/main/assets/database/metro.db").exists())
        val ref = ReplayTest().loadReferenceForTmp()
        val trips = TripTracker(ref.metro!!)
        trips.start(Trip(35, 1, 133), 133)
        val events = trips.onArrived(21)
        // The destination's alarm, not "wrong way".
        assertEquals(listOf(TripEvent.DestinationReached(35)), events)
        assertEquals(0, trips.progress()?.stopsLeft)
    }
}
