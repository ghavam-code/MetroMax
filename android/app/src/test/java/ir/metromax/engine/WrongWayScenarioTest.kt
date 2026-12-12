package ir.metromax.engine

import ir.metromax.model.MotionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * docs/proposals/alarm-scenarios.md, part A: when an arrival is "off the route" (which rings the wrong-way alarm).
 * Network (see [EngineFixture]): line 1 A(1)-B(2)-C(3)-D(4)-E(5), line 2 X(10)-C(3)-Y(11).
 */
class WrongWayScenarioTest : EngineFixture() {
    private fun offRoute(events: List<EngineEvent>) =
        events.filterIsInstance<EngineEvent.OffRoute>().filter { it.boarded }

    private fun ride(origin: Int?, vararg stations: Int): List<EngineEvent> {
        val engine = TrackingEngine(network, knowledge, relaxed)
        val events =
            engine.startTrip(Trip(destinationId = 5, alarmStopsBefore = 0, originId = origin))
                .toMutableList()
        // With one witness the confirmed wrong-way scenario needs a full stationary window.
        stations.forEach { station ->
            repeat(8) { events += scan(engine, MotionState.STILL, cell(100L + station)).events }
            repeat(10) { events += scan(engine, MotionState.MOVING).events }
        }
        return events
    }

    @Test
    fun a1_origin_chosen_and_the_ride_follows_the_plan() =
        assertTrue(offRoute(ride(1, 1, 2, 3)).isEmpty())

    @Test
    fun a2_origin_chosen_and_the_first_station_is_off_the_plan() {
        val wrong = offRoute(ride(2, 10)).single()
        assertEquals(10, wrong.stationId)
    }

    @Test
    fun a3_no_origin_the_first_station_is_where_the_trip_starts() =
        assertTrue(offRoute(ride(null, 10)).isEmpty())

    @Test
    fun a4_no_origin_the_second_station_is_judged() {
        // first 3 (the start), then 2: the plan from 3 to 5 goes to 4
        val wrong = offRoute(ride(null, 3, 2)).single()
        assertEquals(2, wrong.stationId)
        assertTrue(wrong.wrongDirection)
        assertEquals(4, wrong.expectedNextId)
    }

    @Test
    fun a5_one_stop_short_of_the_origin_is_judged_like_any_station_off_the_plan() {
        // It cannot be told apart from riding the wrong way out of the origin: it rings, "no" keeps the trip as it is.
        assertEquals(1, offRoute(ride(2, 1)).single().stationId)
    }

    @Test
    fun movingPastAnUnexpectedStationWithOneWitnessKeepsThePlan() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        engine.startTrip(Trip(5, 0, 3))
        visit(engine, 3)
        repeat(5) {
            val scan = scan(engine, MotionState.MOVING, cell(102), cell(102, slot = 1))
            assertTrue(offRoute(scan.events).isEmpty())
            assertEquals(3, scan.estimate.stationId)
            assertEquals(4, scan.estimate.nextStationId)
        }
        repeat(8) {
            val scan = scan(engine, MotionState.MOVING, cell(104))
            assertTrue(offRoute(scan.events).isEmpty())
        }
        assertEquals(4, engine.currentEstimate().stationId)
    }

    @Test
    fun a7_off_the_plan_later_in_the_ride() {
        val wrong = offRoute(ride(1, 1, 2, 3, 11)).single()
        assertEquals(11, wrong.stationId)
    }
}
