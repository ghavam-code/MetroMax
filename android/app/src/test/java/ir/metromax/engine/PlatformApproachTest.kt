package ir.metromax.engine

import ir.metromax.model.GpsFix
import ir.metromax.model.Line
import ir.metromax.model.METERS_PER_DEGREE_LAT
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import ir.metromax.model.TrackKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformApproachTest {
    private val stops = listOf(1, 2, 3)
    private val network = MetroNetwork(
        listOf(Line("B", "B", "", "", 0, Line.BRT_NETWORK)),
        stops.map { Station(it, "$it", "", (it - 1) * 300 / METERS_PER_DEGREE_LAT, 0.0) },
        listOf(Route("r", "B", "", "", stops)),
        geoBends = mapOf(TrackKey("B", 1, 2) to listOf(150 / METERS_PER_DEGREE_LAT to 0.0)),
    )

    @Test
    fun shortHopsWarnOnceAfterDepartureAndArriveSeparately() {
        val bus = BrtTracker(network, network.stations.associate { it.id to (it.lat!! to it.lon!!) })
        bus.startTrip(Trip(3, originId = 1))
        fun drive(metres: Long, lon: Double = 0.0): EngineUpdate {
            val time = metres * 100
            return bus.onFix(GpsFix(time, metres / METERS_PER_DEGREE_LAT, lon, 8f), time)
        }
        assertNull(drive(0).nearStop)
        assertNull(drive(80, 0.002).nearStop)
        assertEquals(2, drive(90).nearStop)
        assertNull(drive(120).nearStop)
        assertEquals(1, drive(159).estimate.stationId)
        // Nearer than the previous stop at 161 m is still 139 m short of the platform.
        assertEquals(1, drive(161).estimate.stationId)
        assertEquals(2, drive(260).estimate.stationId)
        assertNull(drive(310).nearStop)
        assertEquals(3, drive(390).nearStop)
        assertEquals(3, drive(600).estimate.stationId)
    }

    @Test
    fun azadiDistancesSurviveTheGapWithoutCountingCachedFixes() {
        val approach = PlatformApproach()
        fun sample(time: Long, distance: Double, accuracy: Float) =
            approach.reached(11, distance, GpsFix(time, 0.0, 0.0, accuracy))
        assertFalse(sample(0, 55.0, 14f))
        assertFalse(sample(14_000, 36.0, 17f))
        repeat(3) { assertFalse(sample(18_000, 30.0, 38f)) }
        assertTrue(sample(98_000, 45.0, 30f))
    }

    @Test
    fun expiryAndTargetChangesDiscardEarlierEvidence() {
        val approach = PlatformApproach()
        fun sample(id: Int, time: Long, distance: Double) =
            approach.reached(id, distance, GpsFix(time, 0.0, 0.0, 10f))
        assertFalse(sample(1, 0, 100.0))
        assertFalse(sample(1, 4_000, 55.0))
        assertFalse(sample(2, 20_000, 40.0))
        assertFalse(sample(2, 25_000, 25.0))
        assertFalse(sample(2, 120_000, 26.0))
    }
}
