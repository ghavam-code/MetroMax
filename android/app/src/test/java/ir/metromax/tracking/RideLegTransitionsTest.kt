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

    @Test
    fun transferUsesTheNextLegAndLeavesTheFinalArrivalToTheAlarm() {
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
        assertNull(tracker.metroReached(listOf(EngineEvent.Arrived(140, null, null))))
        tracker.reset()
        assertFalse(tracker.onMiddleLeg)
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
