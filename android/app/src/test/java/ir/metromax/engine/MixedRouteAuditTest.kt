package ir.metromax.engine

import ir.metromax.model.TransitMode
import ir.metromax.planner.Place
import ir.metromax.planner.TripPlanner
import ir.metromax.planner.tripLegs
import org.junit.Assert.*
import org.junit.Test

/** Records the actual morning plans and probes mixed-leg transitions independently of phone permissions. */
class MixedRouteAuditTest {
    @Test fun repeatedOldFixesOrNearbyMetroCannotAdvanceTheBusLeg() {
        val route = WayLegs(Trip(5064, legs = listOf(TripLeg(TransitMode.METRO, listOf(101, 142)),
            TripLeg(TransitMode.BRT, listOf(5062, 5063, 5064)))))
        for (now in 30_000L..45_000L step 3000) assertFalse(route.busReached(5062, 30_000, now, 0))
        for (now in 50_000L..65_000L step 3000) assertFalse(route.busReached(5062, now, now, now))
        for (now in 90_000L..96_000L step 3000) assertFalse(route.busReached(5062, now, now, 65_000))
        assertTrue(route.busReached(5062, 99_000, 99_000, 65_000))
        assertEquals(5064, route.legTrip(5062).destinationId)
    }

    @Test fun morningRoutesUseTheCitiesReference() {
        val ref = ReplayTest().loadReferenceForTmp()
        val net = ref.network
        fun place(id: Int) = net.stationById.getValue(id).let { Place(it.nameFa, it.lat!!, it.lon!!, id) }
        for ((from, to) in listOf(101 to 5064, 5062 to 99)) {
            val plan = TripPlanner(net, ref.lineTimes).plan(place(from), place(to), 9 * 3600)!!
            val legs = plan.tripLegs { net.lineById[it]?.mode }
            println("AUDIT $from->$to rides=" + plan.rides.map { it.stations } + " legs=" + legs)
            assertTrue(plan.rides.isNotEmpty())
            assertEquals(to, plan.rides.last().stations.last())
        }
    }

    @Test fun intermediateEndsAndDuplicatesAreDistinguishableFromTheFinalDestination() {
        for (first in TransitMode.entries.filter { it in setOf(TransitMode.METRO, TransitMode.BRT) }) {
            val other = if (first == TransitMode.METRO) TransitMode.BRT else TransitMode.METRO
            val legs = listOf(TripLeg(first, listOf(1, 2)), TripLeg(other, listOf(3, 4)), TripLeg(first, listOf(5, 6)))
            val route = WayLegs(Trip(6, legs = legs))
            assertTrue(route.ended(2))
            assertFalse(route.ended(2))
            assertTrue(route.ended(4))
            assertTrue(route.isLast)
            assertFalse(route.ended(6))
        }
    }
}
