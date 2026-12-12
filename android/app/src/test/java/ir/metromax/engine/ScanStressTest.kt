package ir.metromax.engine

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Eight hours of scans (one every 3 s = 9,600) through one engine without a restart: the memory it holds must not grow
 * with the hours, and a scan must stay cheap. The scans are a simulated ride played over and over, each round later in
 * time. Skipped when no simulated ride exists. (The journal database's size is estimated by `tools/sim/journal_size.py`.)
 */
class ScanStressTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")

    @Test
    fun eight_hours_of_scans_do_not_leak_or_slow_down() {
        val file = ReplayFixtures.simulatedRides(repo).firstOrNull { it.name.endsWith("-n00.json") }
        assumeTrue(file != null)
        val scans = ReplayFixtures.sessionsOf(file!!).first().scans
        val ref = ReplayTest().loadReferenceForTmp()
        val engine = TrackingEngine(ref.metro, ref.knowledge)
        val total = EIGHT_HOURS_MS / SCAN_EVERY_MS
        val t0 = scans.first().t
        // One warm-up round, so class loading and the first hops are not counted as growth.
        for (i in scans.indices) engine.onScan(
            ReplayFixtures.snapshot(
                scans[i],
                t0 + i * SCAN_EVERY_MS
            )
        )
        val before = usedMemoryMb()
        val started = System.nanoTime()
        for (i in 0 until total.toInt()) {
            val scan = scans[i % scans.size]
            engine.onScan(ReplayFixtures.snapshot(scan, t0 + (scans.size + i) * SCAN_EVERY_MS))
        }
        val perScanMs = (System.nanoTime() - started) / 1e6 / total
        val growth = usedMemoryMb() - before
        println("8 h of scans: %.3f ms per scan, memory growth %d MB".format(perScanMs, growth))
        assertTrue("a scan took $perScanMs ms on average", perScanMs < MAX_MS_PER_SCAN)
        assertTrue("memory grew by $growth MB", growth < MAX_GROWTH_MB)
    }

    private fun usedMemoryMb(): Long {
        repeat(3) { System.gc() }
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
    }

    private companion object {
        const val SCAN_EVERY_MS = 3_000L
        const val EIGHT_HOURS_MS = 8 * 60 * 60 * 1000L
        const val MAX_MS_PER_SCAN = 10.0
        const val MAX_GROWTH_MB = 30
    }
}
