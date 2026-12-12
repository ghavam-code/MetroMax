package ir.metromax.tracking

import ir.metromax.engine.Estimate
import ir.metromax.engine.Trip
import ir.metromax.engine.TripProgress
import ir.metromax.model.GpsFix
import ir.metromax.model.Line
import ir.metromax.model.METERS_PER_DEGREE_LAT
import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import ir.metromax.model.PlannedStop
import ir.metromax.model.Route
import ir.metromax.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceWatchTest {
    private val network = MetroNetwork(
        lines = listOf(Line("l", "1", "خط", "L", 0xFF0000FF, "متروی تهران")),
        stations = listOf(
            Station(1, "a", "a", 35.0, 51.0),
            Station(2, "g", "g", 35.1, 51.0, surface = true),
            Station(3, "u", "u", 35.2, 51.0),
        ),
        routes = listOf(Route("r", "l", "r", "r", listOf(1, 2, 3))),
    )

    private fun est(next: Int?) = Estimate(
        timeMillis = 0,
        stationId = 1,
        probability = 1.0,
        previousStationId = null,
        nextStationId = next,
        candidates = emptyList(),
        motion = MotionState.UNKNOWN,
        knownServing = 0,
        unknownServing = 0,
        trip = null,
        confirmStationId = null
    )

    @Test
    fun staysSilentAt500AndNotifiesAt400WhileMoving() {
        val watch = SurfaceWatch()
        val moving = est(2).copy(motion = MotionState.MOVING)
        fun fix(metres: Double, at: Long = 1_000, accuracy: Float = 10f) =
            GpsFix(at, 35.1 - metres / METERS_PER_DEGREE_LAT, 51.0, accuracy)

        assertNull(watch.check(network, moving, fix(499.0), 1_000))
        assertNull(watch.check(network, moving, fix(401.0), 1_000))
        assertNull(watch.check(network, moving, fix(399.0, accuracy = 51f), 1_000))
        assertNull(watch.check(network, moving, fix(399.0, at = 0), 11_000))
        assertNull(watch.check(network, moving, fix(399.0), 999))
        assertNull(watch.check(network, est(3), fix(399.0), 1_000))
        assertEquals(2, watch.check(network, moving, fix(399.0), 1_000))
        assertNull(watch.check(network, moving, fix(390.0), 1_001))
        assertNull(watch.check(network, moving, fix(499.0), 1_002))
        assertNull(watch.check(network, moving, fix(399.0), 1_003))
        assertNull(watch.check(network, moving, fix(801.0), 1_004))
        assertEquals(2, watch.check(network, moving, fix(399.0), 1_005))
    }

    @Test
    fun the_receiver_is_wanted_at_and_before_a_ground_level_station_only() {
        val w = SurfaceWatch()
        assertEquals(
            true,
            w.wanted(network, est(2))
        )                                  // next stop is on the ground
        assertEquals(
            true,
            w.wanted(network, est(3).copy(stationId = 2))
        )              // standing at one
        assertEquals(
            false,
            w.wanted(network, est(3).copy(stationId = 1))
        )             // underground on both ends
        assertEquals(false, w.wanted(network, null))
    }

    @Test
    fun a_station_with_one_platform_above_and_one_below_follows_the_line_ridden() {
        // Eram-e Sabz: line 5's platform on the ground, line 4's underground
        val st = listOf(
            Station(1, "a", "a", 35.0, 51.0),
            Station(2, "g", "g", 35.1, 51.0, surface = true)
        )
        val two = MetroNetwork(
            lines = listOf(
                Line("l4", "4", "x", "x", 0xFFFFFF00),
                Line("l5", "5", "x", "x", 0xFF00FF00)
            ),
            stations = st,
            routes = listOf(
                Route("r4", "l4", "r", "r", listOf(1, 2), surfaceStationIds = emptySet()),
                Route("r5", "l5", "r", "r", listOf(1, 2), surfaceStationIds = setOf(2)),
            ),
        )
        val w = SurfaceWatch()
        assertEquals(null, w.target(two, est(2).copy(lineId = "l4")))
        assertEquals(2, w.target(two, est(2).copy(lineId = "l5")))
        assertEquals(2, w.target(two, est(2)))              // line unknown: the station's own flag
    }

    @Test
    fun getReadyIsSaidOnlyWhereThePassengerGetsOff() {
        // A trip to 3 changing line at 2: 2 and 3 are "get off" stops, 1 is not; without a trip none is.
        val plan = listOf(
            PlannedStop(1, "l", false),
            PlannedStop(2, "l", true),
            PlannedStop(3, "m", false)
        )
        val trip = TripProgress(
            Trip(3),
            plan,
            stopsLeft = 2,
            totalStops = 2,
            nextStationId = 2,
            nextTransferStationId = 2
        )
        val onTrip = est(2).copy(trip = trip)
        assertTrue(SurfaceWatch.getsOffAt(onTrip, 3))
        assertTrue(SurfaceWatch.getsOffAt(onTrip, 2))
        assertFalse(SurfaceWatch.getsOffAt(onTrip, 1))
        assertFalse(SurfaceWatch.getsOffAt(est(2), 2))
    }
}
