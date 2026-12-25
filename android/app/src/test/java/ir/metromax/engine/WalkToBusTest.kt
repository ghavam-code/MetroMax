package ir.metromax.engine

import ir.metromax.model.GpsFix
import org.junit.Assert.*
import org.junit.Test

/** Synthetic approach on a north-south offset, without a personal GPS trace. */
class WalkToBusTest {
    @Test fun walkThenBoardAndReachTransfer() {
        val ref = ReplayTest().loadReferenceForTmp()
        val bus = requireNotNull(ref.brt)
        val stops = listOf(5064, 5063, 5062)
        val positions = stops.associateWith { id -> bus.stationById.getValue(id).let { it.lat!! to it.lon!! } }
        val tracker = BrtTracker(bus, positions, plannedStops = stops)
        tracker.startTrip(Trip(stops.last(), originId = stops.first()), walking = true)
        val (lat, lon) = positions.getValue(stops.first())
        assertNull(tracker.currentEstimate().stationId)
        for ((i, distance) in listOf(310, 260, 100, 65).withIndex()) {
            val t = (i + 1) * 60000L
            val result = tracker.onFix(GpsFix(t, lat + distance / 110540.0, lon, 9f), t)
            assertTrue(result.events.isEmpty())
            assertNull(result.estimate.stationId)
        }
        assertTrue(tracker.onFix(GpsFix(250000, lat, lon, 85f), 250000).events.isEmpty())
        val arrived = tracker.onFix(GpsFix(300000, lat, lon, 8f), 300000)
        assertEquals(5064, arrived.estimate.stationId)
        assertEquals(1, arrived.events.filterIsInstance<EngineEvent.Arrived>().size)
        assertEquals(5063, arrived.estimate.nextStationId)
        assertTrue(tracker.onFix(GpsFix(303000, lat, lon, 8f), 303000).events.isEmpty())
    }
}
