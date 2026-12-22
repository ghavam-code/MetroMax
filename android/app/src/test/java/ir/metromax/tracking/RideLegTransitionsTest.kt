package ir.metromax.tracking

import ir.metromax.engine.EngineEvent
import ir.metromax.engine.Trip
import ir.metromax.engine.TripLeg
import ir.metromax.model.TransitMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideLegTransitionsTest {
    private val bus = TripLeg(TransitMode.BRT, listOf(5063, 5062))
    private val metro = TripLeg(TransitMode.METRO, listOf(142, 141, 140))
    private val tracker = RideLegTransitions()

    @Test fun previousPlatformCannotUndoPlannedHandover() {
        val otherBus = TripLeg(TransitMode.BRT, listOf(5070, 5071))
        for ((first, second) in listOf(metro to bus, bus to metro, bus to otherBus)) {
            tracker.reset(Trip(second.toId, 1, first.fromId, listOf(first, second)))
            tracker.arrived(first.toId, second.toId)
            val route = requireNotNull(tracker.route)
            assertTrue(route.atTransfer(first.toId))
            assertFalse(route.atTransfer(first.fromId))
            assertEquals(second.toId, route.destination)
        }
    }

    @Test fun displayRetainsTheWholeWayAcrossTheTransferAndClearsWithTheTrip() {
        tracker.reset(Trip(140, 2, 5063, listOf(bus, metro)))
        val first = requireNotNull(tracker.route)
        assertEquals(140, first.destination)
        assertEquals(0, first.position(0, 5063))
        assertEquals(-1, first.position(1, 142))
        tracker.arrived(5062, 140)
        val second = requireNotNull(tracker.route)
        assertEquals(first.legs, second.legs)
        assertEquals(0, first.active)
        assertEquals(bus.stationIds.size, second.position(0, null))
        assertEquals(bus.stationIds.lastIndex, second.position(0, bus.toId))
        assertEquals(-1, second.position(1, bus.toId))
        assertEquals(-1, second.position(1, null))
        assertEquals(1, second.position(1, 141))
        for (single in listOf(Trip(140), Trip(5062), null)) {
            tracker.reset(single)
            assertNull(tracker.route)
        }
    }

    @Test fun transferUsesTheNextLegAndLeavesTheFinalArrivalToTheAlarm() {
        val first = requireNotNull(tracker.reset(Trip(140, 2, 5063, listOf(bus, metro))))
        assertEquals(Trip(5062, 0, 5063), first.trip)
        assertTrue(tracker.onMiddleLeg)
        assertNull(tracker.arrived(5063, 140).next)

        val transfer = tracker.arrived(5062, 140)
        assertTrue(transfer.handled)
        assertEquals(Trip(140, 2, 142), transfer.next?.trip)
        assertFalse(tracker.onMiddleLeg)
        assertFalse(tracker.arrived(140, 140).handled)
    }

    @Test
    fun onlyAConfirmedMetroStopCanTakeOverFromTheBus() {
        tracker.reset(Trip(140, 2, 5063, listOf(bus, metro)))
        assertNull(
            tracker.metroReached(
                listOf(
                    EngineEvent.Arrived(
                        141,
                        null,
                        null,
                        stops = false
                    )
                )
            )
        )

        val next = tracker.metroReached(listOf(EngineEvent.Arrived(141, null, null)))
        assertEquals(Trip(140, 2, 141), next?.trip)
        assertEquals(listOf(141, 140), next?.leg?.stationIds)
        assertNull(next?.transferFromId)
        assertNull(tracker.metroReached(listOf(EngineEvent.Arrived(140, null, null))))
        tracker.reset()
        assertFalse(tracker.onMiddleLeg)
    }

    @Test
    fun confirmedHandoverStartsAtObservedStopOnlyOnce() {
        tracker.reset(Trip(140, 2, 5063, listOf(bus, metro)))
        assertNull(tracker.confirmedMetro(999))
        assertTrue(tracker.onNextLeg(141))
        assertEquals(141, tracker.confirmedMetro(141)?.leg?.fromId)
        assertNull(tracker.confirmedMetro(141))
        tracker.reset(Trip(5062, 1, 142, listOf(metro, bus)))
        assertNull(tracker.confirmedBus(999))
        assertEquals(5063, tracker.confirmedBus(5063)?.leg?.fromId)
        assertNull(tracker.confirmedBus(5063))
    }

    @Test
    fun onlyWalkingFromTheMetroNeedsAPlatformWait() {
        val longer = TripLeg(TransitMode.BRT, listOf(5064, 5063, 5062))
        val trip = Trip(5062, 1, 142, listOf(metro, longer))
        tracker.reset(trip)
        assertEquals(140, tracker.arrived(140, 5062).next?.transferFromId)
        tracker.reset(trip)
        assertNull(tracker.busReached(5063, 30_000, 30_000, 0))
        val next = requireNotNull(tracker.busReached(5063, 39_000, 39_000, 0))
        assertNull(next.transferFromId)
        assertEquals(bus, next.leg)
        assertEquals(trip.legs, tracker.route?.legs)
    }

    @Test
    fun busHandoverWaitsForRepeatedFixesAtThePlannedStop() {
        tracker.reset(Trip(5062, 2, 142, listOf(metro, bus)))
        assertNull(tracker.busReached(5063, 30_000, 30_000, 0))
        assertNull(tracker.busReached(5063, 35_000, 35_000, 0))

        val next = tracker.busReached(5063, 39_000, 39_000, 0)
        assertEquals(Trip(5062, 2, 5063), next?.trip)
        assertEquals(TransitMode.BRT, next?.leg?.mode)
    }
}
