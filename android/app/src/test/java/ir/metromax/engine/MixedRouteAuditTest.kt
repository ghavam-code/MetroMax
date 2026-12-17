package ir.metromax.engine

import ir.metromax.model.TransitMode
import ir.metromax.model.GpsFix
import ir.metromax.planner.Place
import ir.metromax.planner.TripPlanner
import ir.metromax.planner.tripLegs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Records the actual morning plans and probes mixed-leg transitions independently of phone permissions. */
class MixedRouteAuditTest {
    @Test
    fun azadeganDepartureAndMapCountdownReferToTheSameWeekdayTrain() {
        val ref = ReplayTest().loadReferenceForTmp()
        val weekday = ir.metromax.schedule.DayType.WEEKDAY
        val now = 19 * 3600 + 40 * 60 + 44
        val days = ir.metromax.schedule.ServiceDays(weekday, weekday, weekday, now)
        val train = ir.metromax.schedule.TerminalDepartures.next(ref.timetable, days)
            .single { it.stationId == 101 }
        assertEquals("02:46", ir.metromax.schedule.TerminalDepartures.format(train.departS - now))
        assertEquals("19:43", ir.metromax.schedule.TehranClock.hhmm(train.departS))
    }

    @Test
    fun towhidStreetAndModafeanPlatformPreferMetroToAzadegan() {
        val ref = ReplayTest().loadReferenceForTmp()
        val net = ref.network
        fun place(id: Int) = net.stationById.getValue(id).let { Place(it.nameFa, it.lat!!, it.lon!!, id) }
        val destination = place(101)
        val now = 20 * 3600 + 16 * 60
        val routes = ir.metromax.planner.RouteAlternatives(net, ref.lineTimes)
        val street = place(5080).copy(stationId = null)
        val chosen = requireNotNull(routes.preferred(street, destination, now))
        assertEquals(132, chosen.rides.first().stations.first())
        assertEquals(101, chosen.rides.last().stations.last())
        val corrected = requireNotNull(TripPlanner(net, ref.lineTimes).plan(place(132), destination, now, boardHere = true))
        assertEquals(132, corrected.rides.first().stations.first())
        assertEquals(101, corrected.rides.last().stations.last())
        val night = requireNotNull(routes.only(street, destination, 0, TransitMode.BRT))
        assertTrue(night.rides.all { net.lineById[it.lineId]?.mode == TransitMode.BRT })
        val original = Trip(night.rides.last().stations.last(), 2, 5080)
        val guided = ir.metromax.planner.GuidedWay(1, street, destination, night)
        val reroute = ir.metromax.tracking.AutomaticRerouting()
        for (station in listOf(132, 21, 35, 133, 135, 136, 94, 97)) {
            val result = requireNotNull(reroute.correctedRoute(original, station, ref, guided, 1_797_439_581_547L))
            assertEquals(station, result.first.originId)
            assertEquals(101, result.first.destinationId)
            assertEquals(2, result.first.alarmStopsBefore)
            assertEquals(destination, result.second.to)
            assertEquals(TransitMode.METRO, net.lineById[result.second.way.rides.first().lineId]?.mode)
        }
    }

    @Test
    fun gpsPointAtAemmeAtharStartsWithBusBeforeMetroToAzadegan() {
        val ref = ReplayTest().loadReferenceForTmp()
        val network = ref.network
        val busStop = network.stationById.getValue(5064)
        val destination = network.stationById.getValue(101)
        val planner = TripPlanner(network, ref.lineTimes)
        val target = Place(destination.nameFa, destination.lat!!, destination.lon!!, destination.id)
        val stop = Place("", busStop.lat!!, busStop.lon!!)
        // Synthetic approach from about 700 m north; the screenshots do not include a timestamped GPS trace.
        val approach =
            requireNotNull(planner.plan(stop.copy(lat = stop.lat + 0.0063), target, 9 * 3600))
        assertEquals(destination.id, approach.rides.last().stations.last())
        val plan = requireNotNull(planner.plan(stop, target, 9 * 3600))
        val legs = plan.tripLegs { network.lineById[it]?.mode }
        assertEquals(TransitMode.BRT, legs.first().mode)
        val journey = WayLegs(Trip(destination.id, legs = legs))
        assertNull(journey.legTrip().originId)
        assertEquals(listOf(5064, 5063, 5062), legs.first().stationIds.take(3))
        assertEquals(TransitMode.METRO, legs.last().mode)
        assertEquals(destination.id, legs.last().stationIds.last())
        val bus = requireNotNull(ref.brt)
        val positions = bus.stations.filter { it.lat != null && it.lon != null }
            .associate { it.id to (it.lat!! to it.lon!!) }
        val tracker = BrtTracker(bus, positions, plannedStops = legs.first().stationIds)
        tracker.startTrip(journey.legTrip())
        fun observe(id: Int, at: Long, offsetLat: Double = 0.0, accuracy: Float = 12f): EngineUpdate {
            val (lat, lon) = positions.getValue(id)
            return tracker.onFix(ir.metromax.model.GpsFix(at, lat + offsetLat, lon, accuracy), at)
        }

        assertTrue(observe(5064, 7_000, 0.0016, 65f).events.isEmpty())
        val first = observe(5064, 10_000, 0.0016)
        assertTrue(first.events.any { it is EngineEvent.Arrived && it.stationId == 5064 })
        assertFalse(observe(5064, 13_000).events.any { it is EngineEvent.Arrived })
        for ((id, time) in listOf(5063 to 90_000L, 5062 to 150_000L)) {
            assertTrue(observe(id, time - 3_000, accuracy = 65f).events.isEmpty())
            assertTrue(
                observe(
                    id,
                    time
                ).events.any { it is EngineEvent.Arrived && it.stationId == id })
        }
    }

    @Test
    fun transferAtBasijKeepsThePlatformUntilFreshBusFixesAgree() {
        val ref = ReplayTest().loadReferenceForTmp()
        val basij = ref.metro.stationById.getValue(142)
        val bus = requireNotNull(ref.brt)
        val positions = bus.stations.filter { it.lat != null && it.lon != null }
            .associate { it.id to (it.lat!! to it.lon!!) }
        val stops = listOf(5062, 5063, 5064)
        val tracker = BrtTracker(bus, positions, plannedStops = stops)
        tracker.startTrip(Trip(stops.last(), originId = stops.first()), basij)
        assertEquals(basij.id, tracker.currentEstimate().stationId)
        val platform = GpsFix(1_000, basij.lat!!, basij.lon!!, 8f)
        assertEquals(basij.id, tracker.onFix(platform, 1_000).estimate.stationId)
        assertEquals(basij.id, tracker.onFix(null, 2_000).estimate.stationId)
        val (lat, lon) = positions.getValue(stops.first())
        val stop = GpsFix(4_000, lat, lon, 8f)
        assertEquals(basij.id, tracker.onFix(stop, 4_000).estimate.stationId)
        assertEquals(basij.id, tracker.onFix(stop, 7_000).estimate.stationId)
        val fresh = tracker.onFix(stop.copy(timeMillis = 10_000), 10_000)
        assertEquals(stops.first(), fresh.estimate.stationId)
        assertTrue(fresh.events.isEmpty())
    }

    @Test
    fun repeatedOldFixesOrNearbyMetroCannotAdvanceTheBusLeg() {
        val route = WayLegs(
            Trip(
                5064, legs = listOf(
                    TripLeg(TransitMode.METRO, listOf(101, 142)),
                    TripLeg(TransitMode.BRT, listOf(5062, 5063, 5064))
                )
            )
        )
        for (now in 30_000L..45_000L step 3000) assertFalse(route.busReached(5062, 30_000, now, 0))
        for (now in 50_000L..65_000L step 3000) assertFalse(route.busReached(5062, now, now, now))
        for (now in 90_000L..96_000L step 3000) assertFalse(
            route.busReached(
                5062,
                now,
                now,
                65_000
            )
        )
        assertTrue(route.busReached(5062, 99_000, 99_000, 65_000))
        assertEquals(5064, route.legTrip(5062).destinationId)
    }

    @Test
    fun morningRoutesUseTheCitiesReference() {
        val ref = ReplayTest().loadReferenceForTmp()
        val net = ref.network
        fun place(id: Int) =
            net.stationById.getValue(id).let { Place(it.nameFa, it.lat!!, it.lon!!, id) }
        for ((from, to) in listOf(101 to 5064, 5062 to 99)) {
            val plan = TripPlanner(net, ref.lineTimes).plan(place(from), place(to), 9 * 3600)!!
            val legs = plan.tripLegs { net.lineById[it]?.mode }
            println("AUDIT $from->$to rides=" + plan.rides.map { it.stations } + " legs=" + legs)
            assertTrue(plan.rides.isNotEmpty())
            assertEquals(to, plan.rides.last().stations.last())
        }
    }

    @Test
    fun intermediateEndsAndDuplicatesAreDistinguishableFromTheFinalDestination() {
        for (first in TransitMode.entries.filter {
            it in setOf(
                TransitMode.METRO,
                TransitMode.BRT
            )
        }) {
            val other = if (first == TransitMode.METRO) TransitMode.BRT else TransitMode.METRO
            val legs = listOf(
                TripLeg(first, listOf(1, 2)),
                TripLeg(other, listOf(3, 4)),
                TripLeg(first, listOf(5, 6))
            )
            val route = WayLegs(Trip(6, legs = legs))
            assertTrue(route.ended(2))
            assertFalse(route.ended(2))
            assertTrue(route.ended(4))
            assertTrue(route.isLast)
            assertFalse(route.ended(6))
        }
    }
}
