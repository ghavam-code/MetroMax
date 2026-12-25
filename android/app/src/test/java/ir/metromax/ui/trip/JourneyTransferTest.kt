package ir.metromax.ui.trip

import ir.metromax.model.Line
import ir.metromax.model.PlannedStop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A walk between two modes gets off at the ride that ended, not at the next boarding stop. */
class JourneyTransferTest {
    private val bus = Line("brt-3", "3", "۳", "3", 0xFFE91E63, "تندروی تهران")
    private val metro = Line("tehran-7", "7", "۷", "7", 0xFF9C27B0)

    @Test fun walkTransferGetsOffAtTheAlightStop() {
        val ride = JourneyLeg(
            bus,
            listOf(PlannedStop(5064, "brt-3", false), PlannedStop(5062, "brt-3", true)),
            5244, 0, 300,
        )
        val next = JourneyLeg(
            metro,
            listOf(PlannedStop(142, "tehran-7", false), PlannedStop(101, "tehran-7", false)),
            200, 400, 900,
        )
        assertEquals(5062 to 142, transferStops(ride, next))
    }

    @Test fun sameStationTransferKeepsOneStop() {
        val first = JourneyLeg(
            metro,
            listOf(PlannedStop(101, "tehran-3", false), PlannedStop(21, "tehran-3", true)),
            1, 0, 200,
        )
        val second = JourneyLeg(
            metro,
            listOf(PlannedStop(21, "tehran-7", false), PlannedStop(142, "tehran-7", false)),
            2, 300, 600,
        )
        assertEquals(21, transferStops(first, second).first)
        assertNull(transferStops(first, second).second)
    }
}
