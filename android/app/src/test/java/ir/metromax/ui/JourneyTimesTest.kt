package ir.metromax.ui

import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import ir.metromax.ui.trip.JourneyTimes
import org.junit.Assert.assertEquals
import org.junit.Test

class JourneyTimesTest {
    /** Line 7: 1-2-3-4 (4 = Mahdiyeh), line 3: 4-5-6 towards 6 (Azadegan). */
    private val network = MetroNetwork(
        lines = listOf(
            Line("l7", "7", "خط ۷", "", 0xFF7700FF),
            Line("l3", "3", "خط ۳", "", 0xFF00AAFF)
        ),
        stations = (1..6).map { Station(it, "S$it", "S$it", null, null) },
        routes = listOf(
            Route("l7a", "l7", "", "", listOf(1, 2, 3, 4)),
            Route("l3a", "l3", "", "", listOf(4, 5, 6)),
            Route("l3b", "l3", "", "", listOf(6, 5, 4)),
        ),
    )

    @Test
    fun legsTransferAndArrival() {
        val plan = network.plan(1, 6)!!
        val t = JourneyTimes.of(network, plan, eta = null, nowS = 50_000)
        assertEquals(2, t.legs.size)
        assertEquals(1, t.transfers)
        assertEquals(5, t.stops)
        assertEquals("l3", t.legs[1].line.id)
        assertEquals(6, t.legs[1].towardsId)          // "towards Azadegan"
        // 3 hops, walk + wait, 2 hops.
        val expected =
            50_000 + 3 * JourneyTimes.HOP_S + JourneyTimes.TRANSFER_WALK_S + JourneyTimes.TYPICAL_WAIT_S + 2 * JourneyTimes.HOP_S
        assertEquals(expected, t.arriveS)
        assertEquals((expected - 50_000 + 59) / 60, t.minutesLeft)
    }
}
