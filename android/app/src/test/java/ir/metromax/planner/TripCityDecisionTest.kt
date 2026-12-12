package ir.metromax.planner

import ir.metromax.model.City
import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** A mismatch offers the detected city and retains the original endpoints for offline planning. */
class TripCityDecisionTest {
    @Test
    fun tehran_fix_does_not_replace_mashhad_origin() {
        val origin = Place("آزادی", 36.0, 59.0, 1001)
        val destination = origin.copy(name = "الندشت", stationId = 1002)
        assertEquals(
            TripCityDecision(City.MASHHAD, City.TEHRAN, origin, destination),
            TripCityDecision.forTrip(City.MASHHAD, City.TEHRAN, origin, destination)
        )
        val automatic = TripCityDecision.forTrip(City.MASHHAD, City.TEHRAN, null, destination)
        assertNotNull(automatic)
        assertNull(automatic?.from)
        assertNull(TripCityDecision.forTrip(City.MASHHAD, City.MASHHAD, origin, destination))
        assertNull(TripCityDecision.forTrip(City.MASHHAD, null, origin, destination))
    }

    @Test
    fun a_declined_city_change_can_plan_between_its_original_stations() {
        val line = Line("test-1", "1", "", "", 0)
        val from = Place("A", 36.0, 59.0, 10)
        val to = Place("B", 36.0, 59.01, 11)
        val network = MetroNetwork(
            listOf(line), listOf(
                Station(10, "A", "", from.lat, from.lon),
                Station(11, "B", "", to.lat, to.lon)
            ), listOf(Route("east", line.id, "", "", listOf(10, 11)))
        )
        val decision = requireNotNull(TripCityDecision.forTrip(City.MASHHAD, City.TEHRAN, from, to))
        val way =
            requireNotNull(TripPlanner(network).plan(requireNotNull(decision.from), decision.to, 0))
        assertEquals(listOf(10, 11), way.rides.single().stations)
        assertFalse(OfflineRoute(from, to, GuidedWay(1, from, to, way)).matches(null, to))
    }
}
