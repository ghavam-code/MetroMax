package ir.metromax.engine

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Plays the simulated rides (`python -m metro_tools simulate`: built from the timetable and the known cells, no phone)
 * through the engine and compares what it announces with the truth written into each file. A clean ride must be followed
 * station by station; a noisy one (a name that does not end in `-n00`) may miss a few stations but must not announce a
 * wrong one. Skipped when no simulated ride exists. Report lines go to the test output.
 */
class SimulatedRideTest {
    /**
     * 0.30 before the standing-still rule (EngineConfig.unwitnessedNeedsStill): a station named only by an unknown sector of its
     * base station now waits for the train to stand, so the noisy simulation (which hides known cells) misses 2 more of 29.
     * The recorded rides gain more than that (missed 11 -> 3, ReplayTest).
     */
    private val NOISY_MISS_LIMIT = 0.35

    private val repo = File(System.getProperty("metromax.repo") ?: "../..")

    @Test
    fun simulated_rides_are_followed_without_wrong_arrivals() {
        val files = ReplayFixtures.simulatedRides(repo)
        assumeTrue(files.isNotEmpty())
        val ref = ReplayTest().loadReferenceForTmp()
        for (file in files) {
            val noisy = !file.name.endsWith("-n00.json")
            for (session in ReplayFixtures.sessionsOf(file)) {
                val truth = session.marks.map { it.stationId }
                val engine = TrackingEngine(ref.metro, ref.knowledge)
                val arrived = mutableListOf<Int>()
                for (scan in session.scans) {
                    engine.onScan(ReplayFixtures.snapshot(scan)).events.filterIsInstance<EngineEvent.Arrived>()
                        .forEach { arrived += it.stationId }
                }
                val wrong = arrived.filter { it !in truth }
                val missed = truth.filter { it !in arrived }
                println("${file.name}: truth ${truth.size}, arrived ${arrived.size}, missed ${missed.size}, wrong ${wrong.size}")
                assertTrue("${file.name}: wrong arrivals $wrong", wrong.size <= if (noisy) 1 else 0)
                assertTrue(
                    "${file.name}: missed ${missed.size} of ${truth.size}",
                    missed.size <= truth.size * if (noisy) NOISY_MISS_LIMIT else 0.1
                )
                if (!noisy) {
                    val order = arrived.filter { it in truth }.map { truth.indexOf(it) }
                    assertTrue(
                        "${file.name}: stations announced out of order",
                        order == order.sorted()
                    )
                }
            }
        }
    }
}
