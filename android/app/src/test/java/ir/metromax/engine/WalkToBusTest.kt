package ir.metromax.engine

import ir.metromax.model.GpsFix
import org.junit.Assert.*
import org.junit.Test

/** Synthetic approach on a north-south offset, without a personal GPS trace. */
class WalkToBusTest {
    @Test fun walkThenBoardAndReachTransfer() {
        val ref = ReplayTest().loadReferenceForTmp()
        val bus = requireNotNull(ref.brt)
        val stops = listOf(105407, 105417, 105429)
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
        assertEquals(105407, arrived.estimate.stationId)
        assertEquals(1, arrived.events.filterIsInstance<EngineEvent.Arrived>().size)
        assertEquals(105417, arrived.estimate.nextStationId)
        assertTrue(tracker.onFix(GpsFix(303000, lat, lon, 8f), 303000).events.isEmpty())
    }

    @Test fun geographicOriginWithoutStationIdWalksToThePlannedStop() {
        val ref = ReplayTest().loadReferenceForTmp()
        val bus = requireNotNull(ref.brt)
        val stops = listOf(105407, 105417, 105429)
        val positions = stops.associateWith { id -> bus.stationById.getValue(id).let { it.lat!! to it.lon!! } }
        val tracker = BrtTracker(bus, positions, plannedStops = stops)
        tracker.startTrip(Trip(stops.last()), walking = true)
        val (lat, lon) = positions.getValue(stops.first())
        assertNull(tracker.currentEstimate().stationId)
        assertEquals(105407, tracker.currentEstimate().trip?.plan?.firstOrNull()?.stationId)
        assertTrue(tracker.onFix(GpsFix(60_000, lat + 300 / 110540.0, lon, 9f), 60_000).events.isEmpty())
        assertTrue(tracker.onFix(GpsFix(63_000, lat + 177 / 110540.0, lon, 12f), 63_000).events.isEmpty())
        val arrived = tracker.onFix(GpsFix(90_000, lat, lon, 8f), 90_000)
        assertEquals(105407, arrived.estimate.stationId)
        assertEquals(1, arrived.events.filterIsInstance<EngineEvent.Arrived>().size)
        assertTrue(tracker.onFix(GpsFix(93_000, lat, lon, 8f), 93_000).events.isEmpty())
    }

    @Test fun gpsReturningBetweenStopsLeavesWalkWithoutFreezingTheRide() {
        val ref = ReplayTest().loadReferenceForTmp()
        val bus = requireNotNull(ref.brt)
        val stops = listOf(105407, 105417, 105429)
        val positions = stops.associateWith { id -> bus.stationById.getValue(id).let { it.lat!! to it.lon!! } }
        val tracker = BrtTracker(bus, positions, plannedStops = stops)
        tracker.startTrip(Trip(stops.last()), walking = true)
        val first = positions.getValue(105407)
        val second = positions.getValue(105417)
        tracker.onFix(GpsFix(1_000, first.first + 300 / 110540.0, first.second, 9f), 1_000)
        tracker.onFix(null, 20_000)
        val midLat = (first.first + second.first) / 2
        val midLon = (first.second + second.second) / 2
        val between = tracker.onFix(GpsFix(80_000, midLat, midLon, 9f), 80_000)
        assertTrue(between.events.none { it is EngineEvent.Arrived })
        assertNull(between.estimate.stationId)
        val reached = tracker.onFix(GpsFix(140_000, second.first, second.second, 8f), 140_000)
        assertEquals(105417, reached.estimate.stationId)
        assertEquals(1, reached.events.filterIsInstance<EngineEvent.Arrived>().count { it.stationId == 105417 })
        assertFalse(reached.events.any { it is EngineEvent.Arrived && it.stationId == 105407 })
    }

    @Test fun poorGpsAndStandingBesideTheStopDoNotArrive() {
        val (tracker, positions) = walkingTracker()
        val (lat, lon) = positions.getValue(105407)
        assertTrue(tracker.onFix(GpsFix(10_000, lat + 80 / 110540.0, lon, 12f), 10_000).events.isEmpty())
        assertNull(tracker.currentEstimate().stationId)
        assertTrue(tracker.onFix(GpsFix(13_000, lat, lon, 80f), 13_000).events.isEmpty())
        assertNull(tracker.currentEstimate().stationId)
        assertTrue(tracker.onFix(null, 40_000).events.isEmpty())
        assertNull(tracker.currentEstimate().stationId)
    }

    @Test fun aFarJumpDoesNotAnnounceTheBoardingStop() {
        val (tracker, positions) = walkingTracker()
        val first = positions.getValue(105407)
        tracker.onFix(GpsFix(1_000, first.first + 300 / 110540.0, first.second, 9f), 1_000)
        val jumped = tracker.onFix(GpsFix(4_000, first.first + 0.05, first.second, 8f), 4_000)
        assertTrue(jumped.events.none { it is EngineEvent.Arrived })
        assertNull(jumped.estimate.stationId)
    }

    @Test fun aBoardingStopWithoutCoordinatesStaysUnannounced() {
        val ref = ReplayTest().loadReferenceForTmp()
        val bus = requireNotNull(ref.brt)
        val stops = listOf(105407, 105417, 105429)
        val positions = stops.drop(1).associateWith { id -> bus.stationById.getValue(id).let { it.lat!! to it.lon!! } }
        val tracker = BrtTracker(bus, positions, plannedStops = stops)
        tracker.startTrip(Trip(stops.last()), walking = true)
        val second = positions.getValue(105417)
        val update = tracker.onFix(GpsFix(20_000, second.first, second.second, 8f), 20_000)
        assertFalse(update.events.any { it is EngineEvent.Arrived && it.stationId == 105407 })
    }

    @Test fun poorGpsBetweenStopsLeavesWalkWithoutAnnouncingTheBoardingStop() {
        val (tracker, positions) = walkingTracker()
        val first = positions.getValue(105407)
        val second = positions.getValue(105417)
        tracker.onFix(GpsFix(1_000, first.first + 300 / 110540.0, first.second, 12f), 1_000)
        tracker.onFix(null, 20_000)
        val towardSecondLat = first.first + (second.first - first.first) * 0.7
        val towardSecondLon = first.second + (second.second - first.second) * 0.7
        val between = tracker.onFix(GpsFix(80_000, towardSecondLat, towardSecondLon, 80f), 80_000)
        assertTrue(between.events.none { it is EngineEvent.Arrived })
        assertTrue(between.estimate.stationId != 105417)
        val reached = tracker.onFix(GpsFix(140_000, second.first, second.second, 8f), 140_000)
        assertEquals(105417, reached.estimate.stationId)
        assertEquals(1, reached.events.filterIsInstance<EngineEvent.Arrived>().count { it.stationId == 105417 })
        assertFalse(reached.events.any { it is EngineEvent.Arrived && it.stationId == 105407 })
    }

    @Test fun aLongWalkStillWaitsForTheBoardingStop() {
        val (tracker, positions) = walkingTracker()
        val (lat, lon) = positions.getValue(105407)
        assertTrue(tracker.onFix(GpsFix(5_000, lat + 800 / 110540.0, lon, 10f), 5_000).events.isEmpty())
        assertNull(tracker.currentEstimate().stationId)
        val arrived = tracker.onFix(GpsFix(200_000, lat, lon, 8f), 200_000)
        assertEquals(105407, arrived.estimate.stationId)
        assertEquals(1, arrived.events.filterIsInstance<EngineEvent.Arrived>().size)
    }

    @Test fun firstFixAtTheSecondStopDoesNotAnnounceTheMissedBoarding() {
        val (tracker, positions) = walkingTracker()
        val first = positions.getValue(105407)
        val second = positions.getValue(105417)
        tracker.onFix(GpsFix(1_000, first.first + 300 / 110540.0, first.second, 9f), 1_000)
        tracker.onFix(null, 20_000)
        val reached = tracker.onFix(GpsFix(140_000, second.first, second.second, 8f), 140_000)
        assertEquals(105417, reached.estimate.stationId)
        assertEquals(1, reached.events.filterIsInstance<EngineEvent.Arrived>().count { it.stationId == 105417 })
        assertFalse(reached.events.any { it is EngineEvent.Arrived && it.stationId == 105407 })
        assertFalse(tracker.onFix(GpsFix(143_000, second.first, second.second, 8f), 143_000)
            .events.any { it is EngineEvent.Arrived })
    }

    @Test fun aMarkDuringTheWalkEndsWaitingWithoutALaterGpsArrival() {
        val (tracker, positions) = walkingTracker()
        val first = positions.getValue(105407)
        tracker.onFix(GpsFix(1_000, first.first + 300 / 110540.0, first.second, 9f), 1_000)
        val marked = tracker.confirmStation(105407, 4_000)
        assertEquals(1, marked.events.filterIsInstance<EngineEvent.Arrived>().count { it.stationId == 105407 && it.byUser })
        assertEquals(105407, tracker.currentEstimate().stationId)
        val later = tracker.onFix(GpsFix(7_000, first.first, first.second, 8f), 7_000)
        assertFalse(later.events.any { it is EngineEvent.Arrived })
        assertEquals(105407, later.estimate.stationId)
    }

    @Test fun instantaneousJumpCannotEndWalk() {
        val (tracker, positions) = walkingTracker()
        val (lat, lon) = positions.getValue(105407)
        tracker.onFix(GpsFix(1_000, lat + 0.0027, lon, 8f), 1_000)
        val jump = tracker.onFix(GpsFix(2_000, lat, lon, 8f), 2_000)
        assertTrue(jump.events.isEmpty())
        assertNull(jump.estimate.stationId)
        assertEquals(105407, tracker.onFix(GpsFix(90_000, lat, lon, 8f), 90_000).estimate.stationId)
    }

    private fun walkingTracker(): Pair<BrtTracker, Map<Int, Pair<Double, Double>>> {
        val ref = ReplayTest().loadReferenceForTmp()
        val bus = requireNotNull(ref.brt)
        val stops = listOf(105407, 105417, 105429)
        val positions = stops.associateWith { id -> bus.stationById.getValue(id).let { it.lat!! to it.lon!! } }
        val tracker = BrtTracker(bus, positions, plannedStops = stops)
        tracker.startTrip(Trip(stops.last()), walking = true)
        return tracker to positions
    }
}
