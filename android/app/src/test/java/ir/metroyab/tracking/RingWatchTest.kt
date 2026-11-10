package ir.metroyab.tracking

import ir.metroyab.engine.EngineEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RingWatchTest {
    private fun arrived(id: Int, stops: Boolean = true) = EngineEvent.Arrived(id, null, null, stops)

    @Test
    fun nothing_is_counted_when_no_alarm_rings() {
        val ring = RingWatch()
        assertFalse(ring.onArrived(arrived(5), ringing = true))
        ring.start(10, atDestination = true)
        assertFalse(ring.onArrived(arrived(11), ringing = false))
        assertTrue(ring.passed.isEmpty())
    }

    @Test
    fun stops_after_the_alarm_are_counted_once_each_and_through_runs_are_not() {
        val ring = RingWatch()
        ring.start(10, atDestination = true)
        assertTrue(ring.onArrived(arrived(10), ringing = true))   // the alarm's own station
        assertTrue(ring.onArrived(arrived(11), ringing = true))
        assertTrue(ring.onArrived(arrived(11), ringing = true))   // the same stop again
        assertTrue(ring.onArrived(arrived(12, stops = false), ringing = true)) // ran through
        assertTrue(ring.onArrived(arrived(13), ringing = true))
        assertEquals(listOf(11, 13), ring.passed)
    }

    @Test
    fun a_plain_stop_ends_the_trip_only_at_the_destination() {
        val ring = RingWatch()
        ring.start(10, atDestination = true)
        assertEquals(RingWatch.Outcome.Plain(endsTrip = true), ring.onStopRequested(tracking = true, tripDestinationId = 10, hereId = 10))
        ring.start(7, atDestination = false)
        assertEquals(RingWatch.Outcome.Plain(endsTrip = false), ring.onStopRequested(tracking = true, tripDestinationId = 10, hereId = 7))
    }

    @Test
    fun sleeping_through_stops_asks_about_a_new_route() {
        val ring = RingWatch()
        ring.start(10, atDestination = true)
        ring.onArrived(arrived(11), ringing = true)
        ring.onArrived(arrived(12), ringing = true)
        val outcome = ring.onStopRequested(tracking = true, tripDestinationId = 10, hereId = null) as RingWatch.Outcome.Slept
        assertEquals(listOf(11, 12), outcome.missed.passed)
        assertEquals(12, outcome.missed.hereId)           // no estimate: the last stop passed
        assertEquals(10, outcome.missed.destinationId)
        assertEquals(12, ring.rerouteFrom(outcome.missed))
        // At the destination itself a new route makes no sense.
        assertNull(ring.rerouteFrom(outcome.missed.copy(hereId = 10)))
    }

    @Test
    fun without_tracking_a_stop_is_plain_and_reset_forgets_everything() {
        val ring = RingWatch()
        ring.start(10, atDestination = true)
        ring.onArrived(arrived(11), ringing = true)
        assertEquals(RingWatch.Outcome.Plain(endsTrip = false), ring.onStopRequested(tracking = false, tripDestinationId = 10, hereId = 11))
        ring.reset()
        assertNull(ring.station)
        assertTrue(ring.passed.isEmpty())
    }

    @Test
    fun a_train_turning_back_does_not_count_the_same_stations_twice() {
        val ring = RingWatch()
        ring.start(10, atDestination = true)
        listOf(11, 12, 11, 12, 11).forEach { ring.onArrived(arrived(it), ringing = true) }
        assertEquals(listOf(11, 12), ring.passed)
    }
}
