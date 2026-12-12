package ir.metromax.engine

import ir.metromax.model.GpsFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The GPS standing in for the stations during a phone call (owner, Dec 2026). */
class CallGpsFallbackTest : EngineFixture() {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")

    private fun tehran() = run {
        assumeTrue(File(repo, "android/app/src/main/assets/database/metro.db").exists())
        ReplayTest().loadReferenceForTmp().metro!!
    }

    /** A trip on line 7 from Basij to Navvab, standing at Basij. */
    private fun trip(network: ir.metromax.model.MetroNetwork): TripProgress {
        val trips = TripTracker(network)
        trips.start(Trip(35, 1, 142), 142)
        return trips.progress()!!
    }

    private fun at(
        network: ir.metromax.model.MetroNetwork,
        station: Int,
        t: Long,
        accuracy: Float = 20f,
        northM: Double = 0.0
    ): GpsFix {
        val s = network.stationById.getValue(station)
        return GpsFix(t, s.lat!! + northM / 111_000.0, s.lon!!, accuracy, null)
    }

    @Test
    fun a_station_ahead_within_400_m_is_announced_once() {
        val net = tehran()
        val fallback = CallGpsFallback(net)
        val progress = trip(net)
        // Mowlavi (137) is ahead on the way: 300 m from it is enough.
        assertEquals(137, fallback.stationFor(progress, at(net, 137, 1_000, northM = 300.0), 1_000))
        // Once per call.
        assertNull(fallback.stationFor(progress, at(net, 137, 4_000), 4_000))
        // A new call starts afresh.
        fallback.reset()
        assertEquals(137, fallback.stationFor(progress, at(net, 137, 7_000), 7_000))
    }

    @Test
    fun nothing_far_rough_old_behind_or_off_the_way() {
        val net = tehran()
        val fallback = CallGpsFallback(net)
        val progress = trip(net)
        assertNull(
            "500 m away",
            fallback.stationFor(progress, at(net, 137, 1_000, northM = 500.0), 1_000)
        )
        assertNull(
            "a rough fix",
            fallback.stationFor(progress, at(net, 137, 1_000, accuracy = 300f), 1_000)
        )
        assertNull("an old fix", fallback.stationFor(progress, at(net, 137, 1_000), 20_000))
        assertNull(
            "the station the train is at is not ahead",
            fallback.stationFor(progress, at(net, 142, 1_000), 1_000)
        )
        assertNull(
            "a station off the way (line 1's Shush)",
            fallback.stationFor(progress, at(net, 69, 1_000), 1_000)
        )
        assertNull("no trip", fallback.stationFor(null, at(net, 137, 1_000), 1_000))
    }

    @Test
    fun the_gps_arrival_is_the_engines_own_not_a_mark() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        visit(engine, 1)
        engine.startTrip(Trip(destinationId = 5))
        val arrived = engine.confirmByGps(3).filterIsInstance<EngineEvent.Arrived>().single()
        assertEquals(3, arrived.stationId)
        assertFalse(arrived.byUser)
        assertEquals(3, engine.currentEstimate().stationId)
        // A mark stays the person's.
        assertTrue(engine.confirmStation(4).filterIsInstance<EngineEvent.Arrived>().single().byUser)
    }
}
