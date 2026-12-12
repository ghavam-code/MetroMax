package ir.metromax.ui.trip

import ir.metromax.planner.Place
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SelectedOriginWalkTest {
    @Test
    fun onlyLocalApproachesAreShown() {
        val station = Place("station", 35.7, 51.4, 1)
        assertNull(walkToSelectedOrigin(station, station))
        assertNotNull(walkToSelectedOrigin(Place("near", 35.71, 51.4), station))
        assertNull(walkToSelectedOrigin(Place("far", 35.73, 51.4), station))
    }
}
