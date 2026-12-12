package ir.metromax.session

import ir.metromax.planner.Place
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripPlacesTest {
    @Test
    fun anAutomaticResultIsRejectedAfterEitherEndChanges() {
        val destination = Place("Destination", 35.7, 51.4, 1)
        val otherEnd = Place("Other station", 35.8, 51.4, 2)
        val initial = TripPlaces(destination = destination)

        assertTrue(initial.awaitsAutomaticOriginFor(destination))
        assertFalse(initial.copy(destination = otherEnd).awaitsAutomaticOriginFor(destination))
        assertFalse(initial.copy(origin = otherEnd).awaitsAutomaticOriginFor(destination))
        assertFalse(initial.copy(destination = null).awaitsAutomaticOriginFor(destination))
    }
}
