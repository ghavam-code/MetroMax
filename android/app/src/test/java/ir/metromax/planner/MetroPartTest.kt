package ir.metromax.planner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetroPartTest {
    private fun ride(line: String, vararg stations: Int) =
        Leg.Ride(line, stations.toList(), waitSeconds = 60, rideSeconds = 120)

    private fun walk() = Leg.Walk("a", "b", 200, 160)
    private val isMetro = { line: String -> line.startsWith("m") }

    @Test
    fun a_change_of_line_does_not_end_the_metro_part() {
        // Mahdiyeh is where line m3 meets m7: the trip must go on past it, to the end of the second ride.
        val way =
            PlannedWay(listOf(walk(), ride("m3", 1, 2, 94), ride("m7", 94, 95, 96, 97), walk()))
        val part = way.metroPart(isMetro)!!
        assertEquals(1, part.from)
        assertEquals(97, part.to)
        assertEquals(2, part.rides.size)
    }

    @Test
    fun a_walk_or_a_bus_ends_it() {
        val way = PlannedWay(listOf(ride("m3", 1, 2, 94), walk(), ride("m7", 200, 201)))
        val part = way.metroPart(isMetro)!!
        assertEquals(94, part.to)
        assertEquals(1, part.rides.size)
        val bus = PlannedWay(listOf(ride("m3", 1, 2), ride("b1", 2, 5001, 5002)))
        assertEquals(2, bus.metroPart(isMetro)!!.to)
    }

    @Test
    fun a_way_without_a_metro_ride_has_no_metro_part() {
        assertNull(PlannedWay(listOf(walk(), ride("b1", 5001, 5002))).metroPart(isMetro))
        assertNull(PlannedWay(listOf(walk())).metroPart(isMetro))
        // A "ride" of no stops (boarding and leaving at once) is not a ride.
        assertNull(PlannedWay(listOf(ride("m3", 7))).metroPart(isMetro))
    }
}
