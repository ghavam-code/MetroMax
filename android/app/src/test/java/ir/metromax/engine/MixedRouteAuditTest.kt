package ir.metromax.engine

import ir.metromax.model.TransitMode
import ir.metromax.model.GpsFix
import ir.metromax.model.distanceM
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.Place
import ir.metromax.planner.TripPlanner
import ir.metromax.planner.boardingStop
import ir.metromax.planner.initialWalk
import ir.metromax.planner.plannedRideStops
import ir.metromax.planner.tripLegs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Records the actual morning plans and probes mixed-leg transitions independently of phone permissions. */
class MixedRouteAuditTest {
    @Test fun allPatternsPreserveDirectionAndLineSearch() {
        val bus = requireNotNull(ReplayTest().loadReferenceForTmp().brt)
        assertEquals(20, bus.routes.size)
        assertEquals(438, bus.routes.sumOf { it.stopIds.size })
        for (route in bus.routes) {
            val ids = route.stopIds
            val number = bus.lineById.getValue(route.lineId).ref.removePrefix("BRT")
            assertTrue(ids.all { route in bus.busPatterns[it].orEmpty() })
            assertTrue(route.nameFa.isNotBlank() && route.nameEn.isNotBlank())
            val hits = bus.search(number).map { it.id }.toSet()
            assertTrue(hits.containsAll(ids))
            assertEquals(ids, bus.plan(ids.first(), ids.last())?.map { it.stationId })
            assertNull(bus.plan(ids[1], ids.first()))
        }
        assertEquals(bus.search("101"), bus.search("۱۰۱"))
    }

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
        val street = place(101529).copy(stationId = null)
        val chosen = requireNotNull(routes.preferred(street, destination, now))
        assertEquals(132, chosen.rides.first().stations.first())
        assertEquals(101, chosen.rides.last().stations.last())
        val corrected = requireNotNull(TripPlanner(net, ref.lineTimes).plan(place(132), destination, now, boardHere = true))
        assertEquals(132, corrected.rides.first().stations.first())
        assertEquals(101, corrected.rides.last().stations.last())
        // With reviewed crossings a bus-only ride plus a final walk is now possible.
        val approvedNight = requireNotNull(routes.only(street, destination, 0, TransitMode.BRT))
        assertTrue(approvedNight.rides.all { net.lineById[it.lineId]?.mode == TransitMode.BRT })
        assertTrue(approvedNight.rides.isNotEmpty())
        assertTrue(approvedNight.legs.last() is ir.metromax.planner.Leg.Walk)
        for (ride in approvedNight.rides) {
            assertTrue(requireNotNull(ref.brt).routes.any {
                it.lineId == ride.lineId && it.stopIds.windowed(ride.stations.size).contains(ride.stations)
            })
        }
        val night = ir.metromax.planner.PlannedWay(listOf(
            ir.metromax.planner.Leg.Ride("brt-4", listOf(101529, 101), 0, 0)
        ))
        val original = Trip(night.rides.last().stations.last(), 2, 101529)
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
        val busStop = network.stationById.getValue(105407)
        val destination = network.stationById.getValue(101)
        val planner = TripPlanner(network, ref.lineTimes)
        val target = Place(destination.nameFa, destination.lat!!, destination.lon!!, destination.id)
        val stop = Place("", busStop.lat!!, busStop.lon!!)
        // Synthetic approach from about 700 m north; the screenshots do not include a timestamped GPS trace.
        val approach =
            requireNotNull(planner.plan(stop.copy(lat = stop.lat + 0.0063), target, 9 * 3600))
        assertEquals(destination.id, approach.rides.last().stations.last())
        val from = stop.copy(lat = stop.lat + 0.0027)
        val plan = requireNotNull(planner.plan(from, target, 9 * 3600))
        val legs = plan.tripLegs { network.lineById[it]?.mode }
        assertEquals(TransitMode.BRT, legs.first().mode)
        val parent = Trip(destination.id, legs = legs)
        val journey = WayLegs(parent)
        assertNull(journey.legTrip().originId)
        assertEquals(listOf(105407, 105417, 105429), legs.first().stationIds.take(3))
        assertEquals(TransitMode.METRO, legs.last().mode)
        assertEquals(destination.id, legs.last().stationIds.last())
        val guide = GuidedWay(1, from, target, plan)
        assertEquals(105407, guide.boardingStop())
        assertTrue(guide.initialWalk(105407) != null)
        assertEquals(105407, journey.legTrip().originId ?: legs.first().fromId)
        val bus = requireNotNull(ref.brt)
        val positions = bus.stations.filter { it.lat != null && it.lon != null }
            .associate { it.id to (it.lat!! to it.lon!!) }
        val tracker = BrtTracker(bus, positions, plannedStops = legs.first().stationIds)
        tracker.startTrip(journey.legTrip(), walking = true)
        assertNull(tracker.currentEstimate().stationId)
        assertEquals(105407, tracker.currentEstimate().trip?.plan?.firstOrNull()?.stationId)
        fun observe(id: Int, at: Long, offsetLat: Double = 0.0, accuracy: Float = 12f): EngineUpdate {
            val (lat, lon) = positions.getValue(id)
            return tracker.onFix(GpsFix(at, lat + offsetLat, lon, accuracy), at)
        }
        fun metres(id: Int, offsetLat: Double) =
            distanceM(positions.getValue(id).first + offsetLat, positions.getValue(id).second,
                positions.getValue(id).first, positions.getValue(id).second)

        assertTrue(metres(105407, 0.0027) > 290)
        assertTrue(observe(105407, 4_000, 0.0027).events.isEmpty())
        assertNull(tracker.currentEstimate().stationId)
        assertTrue(metres(105407, 0.0016) in 170.0..190.0)
        assertTrue(observe(105407, 7_000, 0.0016, 65f).events.isEmpty())
        assertTrue(observe(105407, 10_000, 0.0016).events.isEmpty())
        assertNull(tracker.currentEstimate().stationId)
        for ((i, offset) in listOf(0.0012, 0.0008, 0.0006).withIndex()) {
            assertTrue(metres(105407, offset) > 60)
            val step = observe(105407, 13_000L + i * 3_000, offset)
            assertTrue(step.events.none { it is EngineEvent.Arrived })
            assertNull(step.estimate.stationId)
        }
        val first = observe(105407, 25_000)
        assertEquals(1, first.events.filterIsInstance<EngineEvent.Arrived>().count { it.stationId == 105407 })
        assertEquals(105407, first.estimate.stationId)
        assertFalse(observe(105407, 28_000).events.any { it is EngineEvent.Arrived })
        for ((id, time) in listOf(105417 to 90_000L, 105429 to 150_000L)) {
            assertTrue(observe(id, time - 3_000, accuracy = 65f).events.isEmpty())
            val reached = observe(id, time)
            assertEquals(1, reached.events.filterIsInstance<EngineEvent.Arrived>().count { it.stationId == id })
            assertFalse(observe(id, time + 3_000).events.any { it is EngineEvent.Arrived })
        }
        assertTrue(journey.ended(105429))
        assertEquals(TransitMode.METRO, journey.current.mode)
        assertEquals(legs.last().fromId, journey.legTrip().originId)
    }

    @Test
    fun geographicWalkMissedBoardingStillReachesTheNextStop() {
        val ref = ReplayTest().loadReferenceForTmp()
        val network = ref.network
        val busStop = network.stationById.getValue(105407)
        val destination = network.stationById.getValue(101)
        val from = Place("", busStop.lat!! + 0.0027, busStop.lon!!)
        val target = Place(destination.nameFa, destination.lat!!, destination.lon!!, destination.id)
        val plan = requireNotNull(TripPlanner(network, ref.lineTimes).plan(from, target, 9 * 3600))
        val legs = plan.tripLegs { network.lineById[it]?.mode }
        val guide = GuidedWay(2, from, target, plan)
        val stops = legs.first().stationIds
        val bus = requireNotNull(ref.brt)
        val positions = bus.stations.filter { it.lat != null && it.lon != null }
            .associate { it.id to (it.lat!! to it.lon!!) }
        val tracker = BrtTracker(bus, positions, plannedStops = stops)
        tracker.startTrip(WayLegs(Trip(destination.id, legs = legs)).legTrip(), walking = guide.initialWalk(guide.boardingStop()) != null)
        val first = positions.getValue(stops.first())
        tracker.onFix(GpsFix(1_000, first.first + 0.0027, first.second, 10f), 1_000)
        tracker.onFix(null, 20_000)
        val second = positions.getValue(stops[1])
        val recovered = tracker.onFix(GpsFix(80_000, second.first, second.second, 9f), 80_000)
        assertEquals(stops[1], recovered.estimate.stationId)
        assertEquals(1, recovered.events.filterIsInstance<EngineEvent.Arrived>().size)
        assertFalse(recovered.events.any { it is EngineEvent.Arrived && it.stationId == stops.first() })
        assertTrue(guide.plannedRideStops().isNotEmpty())
    }

    @Test
    fun transferAtBasijKeepsThePlatformUntilFreshBusFixesAgree() {
        val ref = ReplayTest().loadReferenceForTmp()
        val basij = ref.metro.stationById.getValue(142)
        val bus = requireNotNull(ref.brt)
        val positions = bus.stations.filter { it.lat != null && it.lon != null }
            .associate { it.id to (it.lat!! to it.lon!!) }
        val stops = listOf(105427, 105415, 105409)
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
                105409, legs = listOf(
                    TripLeg(TransitMode.METRO, listOf(101, 142)),
                    TripLeg(TransitMode.BRT, listOf(105427, 105415, 105409))
                )
            )
        )
        for (now in 30_000L..45_000L step 3000) assertFalse(route.busReached(105427, 30_000, now, 0))
        for (now in 50_000L..65_000L step 3000) assertFalse(route.busReached(105427, now, now, now))
        for (now in 90_000L..96_000L step 3000) assertFalse(
            route.busReached(
                105427,
                now,
                now,
                65_000
            )
        )
        assertTrue(route.busReached(105427, 99_000, 99_000, 65_000))
        assertEquals(105409, route.legTrip(105427).destinationId)
    }

    @Test
    fun morningRoutesUseTheCitiesReference() {
        val ref = ReplayTest().loadReferenceForTmp()
        val net = ref.network
        fun place(id: Int) =
            net.stationById.getValue(id).let { Place(it.nameFa, it.lat!!, it.lon!!, id) }
        for ((from, to) in listOf(101 to 105409, 105427 to 99)) {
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
