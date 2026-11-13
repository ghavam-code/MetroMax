package ir.metroyab.tracking

import ir.metroyab.engine.Estimate
import ir.metroyab.model.GpsFix
import ir.metroyab.model.Line
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.Route
import ir.metroyab.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SurfaceWatchTest {
    // 0.0045 deg of latitude is about 500 m.
    private val network = MetroNetwork(
        lines = listOf(Line("l", "1", "خط", "L", 0xFF0000FF, "متروی تهران")),
        stations = listOf(
            Station(1, "a", "a", 35.0, 51.0), Station(2, "g", "g", 35.1, 51.0, surface = true), Station(3, "u", "u", 35.2, 51.0),
        ),
        routes = listOf(Route("r", "l", "r", "r", listOf(1, 2, 3))),
            )
    private fun est(next: Int?) = Estimate(timeMillis = 0, stationId = 1, probability = 1.0, previousStationId = null, nextStationId = next, candidates = emptyList(), motion = ir.metroyab.model.MotionState.UNKNOWN, knownServing = 0, unknownServing = 0, trip = null, confirmStationId = null)
    private fun fix(dLat: Double, acc: Float = 10f, at: Long = 0) = GpsFix(at, 35.1 - dLat, 51.0, acc, null)

    @Test fun says_near_once_at_500m_and_again_only_after_moving_away() {
        val w = SurfaceWatch()
        assertNull(w.check(network, est(2), fix(0.0060), 0))
        assertEquals(2, w.check(network, est(2), fix(0.0040), 0))
        assertNull(w.check(network, est(2), fix(0.0020), 0))
        assertNull(w.check(network, est(2), fix(0.0100), 0)) // away: re-armed
        assertEquals(2, w.check(network, est(2), fix(0.0040), 0))
    }

    @Test fun ignores_stale_or_rough_fix_and_underground_stations() {
        val w = SurfaceWatch()
        assertNull(w.check(network, est(2), fix(0.0020, acc = 200f), 0))
        assertNull(w.check(network, est(2), fix(0.0020, at = 0), 60_000))
        assertNull(w.check(network, est(3), fix(0.0020), 0))
        assertNull(w.check(network, est(null), fix(0.0020), 0))
    }

    @Test fun the_receiver_is_wanted_at_and_before_a_ground_level_station_only() {
        val w = SurfaceWatch()
        assertEquals(true, w.wanted(network, est(2)))                                  // next stop is on the ground
        assertEquals(true, w.wanted(network, est(3).copy(stationId = 2)))              // standing at one
        assertEquals(false, w.wanted(network, est(3).copy(stationId = 1)))             // underground on both ends
        assertEquals(false, w.wanted(network, null))
    }

    @Test fun a_station_with_one_platform_above_and_one_below_follows_the_line_ridden() {
        // Eram-e Sabz: line 5's platform on the ground, line 4's underground
        val st = listOf(Station(1, "a", "a", 35.0, 51.0), Station(2, "g", "g", 35.1, 51.0, surface = true))
        val two = MetroNetwork(
            lines = listOf(Line("l4", "4", "x", "x", 0xFFFFFF00), Line("l5", "5", "x", "x", 0xFF00FF00)),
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
}
