package ir.metromax.planner

import ir.metromax.data.guide.GuideData
import ir.metromax.data.reference.BrtPlatformAsset
import ir.metromax.engine.ReplayTest
import ir.metromax.engine.Trip
import ir.metromax.engine.TripEvent
import ir.metromax.engine.TripTracker
import ir.metromax.model.BrtPlatforms
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Logical BRT destinations consider every platform; an explicit platform stays exact. */
class BrtDestinationTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")
    private val json = Json { ignoreUnknownKeys = true }
    private val guide = json.decodeFromString(
        GuideData.serializer(),
        File(repo, "android/app/src/main/assets/guide/attractions.json").readText(),
    )
    private val ref = ReplayTest().loadReferenceForTmp()
    private val planner = TripPlanner(ref.network, ref.lineTimes)

    @Before
    fun loadPlatforms() {
        BrtPlatforms.install(
            BrtPlatformAsset.parse(
                File(repo, "android/app/src/main/assets/database/brt_platforms.csv").readText()
            )
        )
        PlatformWalks.install(
            File(repo, "android/app/src/main/assets/database/brt_transfers.csv").readText()
        )
    }

    /** Both directions stay reachable after grouping, even beyond the twelfth result. */
    @Test fun lineSearchIncludesEachLogicalStopOnce() {
        val network = ref.network
        val search = ir.metromax.ui.live.StationSuggestions(network, emptyMap(), emptyList(), emptyList())
        for (number in 101..110) {
            val stops = network.routes.filter { it.lineId == "brt-${number - 100}" }.flatMap { it.stationIds }
            val expected = stops.map(BrtPlatforms::logical).toSet()
            assertTrue(expected.isNotEmpty())
            val persian = number.toString().map { '۰' + it.digitToInt() }.joinToString("")
            for (query in listOf(number.toString(), "BRT$number", persian)) {
                val ids = search.find(query, emptyList()).map { it.station.id }
                assertEquals(query, expected, ids.map(BrtPlatforms::logical).toSet())
                assertEquals(query, expected.size, ids.size)
                assertTrue(ids.flatMap(BrtPlatforms::platforms).containsAll(stops))
            }
        }
    }

    private fun at(id: Int) =
        ref.network.stationById.getValue(id).let {
            Place(
                it.nameFa, it.lat!!, it.lon!!, it.id,
                if (BrtPlatforms.isPlatform(id)) ir.metromax.model.PlaceKind.PLATFORM
                else ir.metromax.model.PlaceKind.STATION,
            )
        }

    private fun logical(id: Int) =
        ref.network.stationById.getValue(id).let {
            Place(it.nameFa, it.lat!!, it.lon!!, it.id, ir.metromax.model.PlaceKind.LOGICAL)
        }

    @Test
    fun fiftyFourCloserPlatformsStayInsideTheirLogicalStop() {
        val added = guide.places.filter { it.src == "z" && it.p != null && it.p != it.s }
        assertEquals(54, added.size)
        for (place in added) {
            val closer = place.p!!
            assertEquals(place.s, guide.logicalOf(place.s))
            assertEquals(place.s, BrtPlatforms.logical(closer))
            assertTrue(closer in BrtPlatforms.platforms(place.s))
            assertNotEquals(place.s, closer)
            assertEquals(place.s, guide.routeStation(place.s))
            assertEquals(closer, guide.routeStation(closer))
            assertTrue(BrtPlatforms.access(place.s, ir.metromax.model.PlaceKind.LOGICAL).containsAll(listOf(place.s, closer)))
            assertEquals(listOf(closer), BrtPlatforms.access(closer, ir.metromax.model.PlaceKind.PLATFORM))
            if (place.s == BrtPlatforms.logical(place.s)) {
                assertEquals(listOf(place.s), BrtPlatforms.access(place.s, ir.metromax.model.PlaceKind.PLATFORM))
            }
        }
        assertTrue(added.any { it.n.contains("مهرگان") && it.s == 103415 && it.p == 103417 })
        assertTrue(added.any { it.n.contains("گمنام") && it.s == 105579 && it.p == 105581 })
        assertTrue(added.any { it.n.contains("قیام") && it.s == 105175 && it.p == 105177 })
    }

    @Test
    fun fiftyFourPoiCoordinatesChooseAReachablePlatformOfTheLogicalStop() {
        // Keep the exact pre-approval exit assertions as a baseline for the expanded graph.
        val source = File(repo, "android/app/src/main/assets/database/brt_transfers.csv").readLines()
        val baseline = source.take(1) + source.filter { it.startsWith("142,10542") }
        assertEquals(3, baseline.size)
        PlatformWalks.install(baseline.joinToString("\n"))
        try {
            checkPreviousExits()
        } finally {
            loadPlatforms()
        }
        val expanded = TripPlanner(ref.network, ref.lineTimes)
        val points = guide.places.filter { it.src == "z" && it.p != null && it.p != it.s }
        assertEquals(54, points.size)
        for (point in points) {
            val stop = requireNotNull(point.p)
            val routes = requireNotNull(ref.brt).routes
            val line = routes.filter { stop in it.stopIds }.maxBy { it.stopIds.indexOf(stop) }
            val from = at(if (line.stopIds.first() == stop) line.stopIds.last() else line.stopIds.first())
            for (to in listOf(at(stop), Place(point.n, point.lat!!, point.lon!!))) {
                val old = requireNotNull(planner.plan(from, to, 12 * 3600))
                val way = requireNotNull(expanded.plan(from, to, 12 * 3600))
                assertTrue(point.n, way.legs.sumOf { it.seconds } <= old.legs.sumOf { it.seconds })
                for (ride in way.rides.filter { it.lineId.startsWith("brt-") }) {
                    assertTrue(point.n, routes.any { it.lineId == ride.lineId &&
                        it.stopIds.windowed(ride.stations.size).contains(ride.stations) })
                }
                if (to.stationId != null) {
                    val end = way.legs.last()
                    if (end is Leg.Ride) assertEquals(stop, end.stations.last())
                    else assertEquals(to.name, (end as Leg.Walk).to)
                }
            }
        }
    }

    private fun checkPreviousExits() {
        val added = guide.places.filter { it.src == "z" && it.p != null && it.p != it.s }
        assertEquals(54, added.size)
        val log = StringBuilder()
        var routed = 0
        var brtExit = 0
        var explicitKept = 0
        val origin = at(142)
        for (place in added) {
            val lat = requireNotNull(place.lat)
            val lon = requireNotNull(place.lon)
            val poi = Place(place.n, lat, lon)
            val nearby = Place("نزدیک ${place.n}", lat + 0.002, lon)
            val nearbyWay = requireNotNull(planner.plan(nearby, poi, 12 * 3600)) { place.n }
            assertTrue(nearbyWay.legs.any { it is Leg.Walk && it.meters >= 0 })
            val mixed = planner.plan(origin, poi, 12 * 3600) ?: nearbyWay
            assertTrue(mixed.legs.any { it is Leg.Walk && it.meters >= 0 })
            val destPlat = place.p!!
            val route = requireNotNull(ref.brt).routes
                .filter { destPlat in it.stopIds }
                .maxBy { it.stopIds.indexOf(destPlat) }
            val idx = route.stopIds.indexOf(destPlat)
            val fromId = if (idx > 0) route.stopIds.first() else route.stopIds.last()
            val way = requireNotNull(planner.plan(at(fromId), poi, 12 * 3600)) {
                "${place.n} from $fromId to ${place.p}"
            }
            routed++
            val lastRide = way.rides.lastOrNull()
            val exit = lastRide?.stations?.lastOrNull()
            var metres = -1.0
            if (exit != null && BrtPlatforms.isPlatform(exit)) {
                // Both hospitals near 102183 have a closer walking exit on the same direction.
                val expectedExit = if (destPlat == 102183) 103253 else destPlat
                assertEquals(place.n, expectedExit, exit)
                assertTrue(place.n, ref.brt!!.routes.any { candidate ->
                    candidate.lineId == lastRide!!.lineId &&
                        candidate.stopIds.windowed(lastRide.stations.size).contains(lastRide.stations)
                })
                val exitStation = ref.network.stationById.getValue(exit)
                metres = ir.metromax.model.distanceM(lat, lon, exitStation.lat!!, exitStation.lon!!)
                assertTrue("${place.n} exit $exit is ${metres.toInt()} m from the POI", metres <= 3000.0)
                brtExit++
                val (destId, destKind) = poi.trackedDestination(exit)
                assertEquals(exit, destId)
                assertEquals(ir.metromax.model.PlaceKind.PLATFORM, destKind)
                val sibling = BrtPlatforms.platforms(BrtPlatforms.logical(exit)).firstOrNull { it != exit }
                if (sibling != null) {
                    val tracker = ir.metromax.engine.TripTracker(requireNotNull(ref.brt))
                    tracker.start(
                        ir.metromax.engine.Trip(destId, originId = lastRide!!.stations.first(), destinationKind = destKind),
                        lastRide.stations.first(),
                    )
                    assertFalse(tracker.onArrived(sibling).any { it is ir.metromax.engine.TripEvent.DestinationReached })
                }
            }
            val explicit = requireNotNull(planner.plan(at(fromId), at(place.p!!), 12 * 3600)) { "${place.n} platform" }
            val explicitExit = explicit.rides.lastOrNull()?.stations?.lastOrNull()
            assertEquals(place.n, place.p, explicitExit)
            explicitKept++
            assertEquals(listOf(place.p), BrtPlatforms.access(place.p, ir.metromax.model.PlaceKind.PLATFORM))
            log.appendLine(
                "${place.n}\ts=${place.s}\tp=${place.p}\texit=$exit\texplicit=$explicitExit\t" +
                    "board=${lastRide?.stations?.firstOrNull()}\tline=${lastRide?.lineId}\tmetres=${metres.toInt()}\tfrom=$fromId"
            )
        }
        File(repo, "work/database-brt-final-qa/05-brt-routing").mkdirs()
        File(repo, "work/database-brt-final-qa/05-brt-routing/poi54-routes.txt").writeText(
            "routed=$routed brtExit=$brtExit explicitKept=$explicitKept\n$log"
        )
        assertEquals(54, routed)
        assertTrue("BRT exits $brtExit", brtExit == added.size)
        assertEquals(54, explicitKept)
        val mehrgan = added.first { it.n.contains("مهرگان") }
        val poi = Place(mehrgan.n, mehrgan.lat!!, mehrgan.lon!!)
        val way = requireNotNull(planner.plan(Place("نزدیک مهرگان", mehrgan.lat!! + 0.002, mehrgan.lon!!), poi, 12 * 3600))
        assertTrue(way.legs.any { it is Leg.Walk })
        val pinned = planner.plan(at(103417), at(103415), 12 * 3600)
        if (pinned?.rides?.lastOrNull() != null) {
            assertEquals(103415, pinned.rides.last().stations.last())
        } else {
            assertEquals(listOf(103415), BrtPlatforms.access(103415, ir.metromax.model.PlaceKind.PLATFORM))
            assertFalse(PlatformWalks.approved(103417, 103415))
        }
        val sibling = planner.plan(at(103415), at(103417), 12 * 3600)
        if (sibling?.rides?.lastOrNull() != null) {
            assertEquals(103417, sibling.rides.last().stations.last())
        } else {
            assertEquals(listOf(103417), BrtPlatforms.access(103417, ir.metromax.model.PlaceKind.PLATFORM))
            assertFalse(PlatformWalks.approved(103415, 103417))
        }
    }

    @Test
    fun namedStopsLinesAndOneWayPlatformsKeepTheChosenEnd() {
        val names = listOf(
            103415 to "سی و دوم",
            105407 to "ائمه اطهار",
            105415 to "قصر فیروزه",
            105427 to "محلاتی",
            105422 to "پاسدارگمنام",
            105175 to "قیام",
        )
        for ((id, name) in names) {
            assertTrue(ref.network.stationById.getValue(id).nameFa.contains(name) ||
                ref.network.search(name).any { it.id == id })
            assertEquals(listOf(id), BrtPlatforms.access(id, ir.metromax.model.PlaceKind.PLATFORM))
        }
        val line101 = requireNotNull(ref.brt).routes.filter { it.lineId == "brt-1" }
        val line103 = requireNotNull(ref.brt).routes.filter { it.lineId == "brt-3" }
        assertEquals(2, line101.size)
        assertEquals(2, line103.size)
        assertTrue(105429 in line103.flatMap { it.stopIds } || 105427 in line103.flatMap { it.stopIds })
        val oneWay = 102953
        assertEquals(listOf(oneWay), BrtPlatforms.access(oneWay, ir.metromax.model.PlaceKind.PLATFORM))
        val route = requireNotNull(ref.brt).routes.first { oneWay in it.stopIds }
        assertEquals("brt-1:B", route.id)
        val next = route.stopIds[1]
        val planned = requireNotNull(planner.plan(at(oneWay), at(next), 12 * 3600))
        assertEquals(next, planned.rides.last().stations.last())
        assertEquals(route.lineId, planned.rides.last().lineId)
        val reverseIds = requireNotNull(ref.brt).routes.filter { it.lineId == route.lineId && it.id != route.id }
            .flatMap { it.stopIds }
        assertFalse(oneWay in reverseIds)
        assertEquals(listOf(105429), BrtPlatforms.access(105429, ir.metromax.model.PlaceKind.PLATFORM))
        val logicalMahallati = logical(105427)
        val either = requireNotNull(planner.plan(at(142), logicalMahallati, 12 * 3600))
        val last = either.rides.lastOrNull()?.stations?.last()
        if (last != null) assertTrue(last == 105427 || last == 105429)
        else assertTrue(either.legs.any { it is Leg.Walk })
    }

    @Test
    fun logicalDestinationMayFinishOnEitherPlatform() {
        val fromB = requireNotNull(planner.plan(at(105429), logical(105427), 12 * 3600))
        val last = fromB.rides.lastOrNull()?.stations?.last() ?: 105429
        assertTrue(last == 105427 || last == 105429)
        val explicit = requireNotNull(planner.plan(at(105429), at(105429), 12 * 3600))
        assertEquals(105429, explicit.rides.lastOrNull()?.stations?.last() ?: 105429)
    }

    @Test
    fun trackerTreatsSiblingArrivalAsLogicalDestinationOnly() {
        val tracker = TripTracker(requireNotNull(ref.brt))
        tracker.start(Trip(105427, originId = 105429, destinationKind = ir.metromax.model.PlaceKind.LOGICAL), 105429)
        val events = tracker.onArrived(105429)
        assertTrue(events.any { it is TripEvent.DestinationReached && it.destinationId == 105427 })
        val pinned = TripTracker(requireNotNull(ref.brt))
        pinned.start(Trip(105429, originId = 105427, destinationKind = ir.metromax.model.PlaceKind.PLATFORM), 105427)
        val other = pinned.onArrived(105427)
        assertFalse(other.any { it is TripEvent.DestinationReached })
        val sameId = TripTracker(requireNotNull(ref.brt))
        sameId.start(Trip(105427, originId = 105429, destinationKind = ir.metromax.model.PlaceKind.PLATFORM), 105429)
        assertFalse(sameId.onArrived(105429).any { it is TripEvent.DestinationReached })
    }

    @Test
    fun trackedDestinationKeepsTheChosenKind() {
        val logical = Place("سی و دوم", 35.74, 51.41, 103415, ir.metromax.model.PlaceKind.LOGICAL)
        assertEquals(103415 to ir.metromax.model.PlaceKind.LOGICAL, logical.trackedDestination(103417))
        val platform = Place("سی و دوم", 35.74, 51.41, 103417, ir.metromax.model.PlaceKind.PLATFORM)
        assertEquals(103417 to ir.metromax.model.PlaceKind.PLATFORM, platform.trackedDestination(103415))
        val point = Place("بیمارستان مهرگان", 35.74, 51.41)
        assertEquals(103417 to ir.metromax.model.PlaceKind.PLATFORM, point.trackedDestination(103417))
        assertEquals(listOf(103415), BrtPlatforms.access(103415, ir.metromax.model.PlaceKind.PLATFORM))
        assertTrue(BrtPlatforms.access(103415, ir.metromax.model.PlaceKind.LOGICAL).contains(103417))
    }

    @Test
    fun azadeganRoutes() {
        val origin = at(ref.network.stations.single { it.nameFa == "آزادگان" && !BrtPlatforms.isPlatform(it.id) }.id)
        val routes = RouteAlternatives(ref.network, ref.lineTimes)
        val now = 12 * 3600
        val network = ref.network
        for (query in listOf("ائمه اطهار", "Aemmeh Athar")) {
            assertEquals(listOf(105407), network.stopSearch(query).map { it.id })
        }
        for (id in listOf(105407, 105409)) {
            val hospital = guide.placesOf(id).single { it.poi == 89 }
            assertEquals(105409, hospital.p)
        }
        val exact = routes.preferred(origin, at(105407), now)
        val option = requireNotNull(routes.otherPlatform(origin, at(105407), now, exact))
        assertEquals(105409, option.stop.stationId)
        assertEquals(14, option.metres)
        assertEquals(11, option.seconds)
        assertEquals(listOf(105427, 105415, 105409), option.way.rides.last().stations)
        assertEquals(option.way, routes.preferred(origin, logical(105407), now))
        assertEquals(option.way, routes.preferred(origin, at(105409), now))
        assertEquals(listOf(105407, 105417, 105429),
            routes.preferred(logical(105407), origin, now)!!.rides.first().stations)
        for (end in listOf(logical(105407), at(105407), at(105409))) {
            for ((a, b) in listOf(origin to end, end to origin)) {
                val way = RouteAlternatives(ref.network, ref.lineTimes).preferred(a, b, 12 * 3600)
                println("PATH ${a.stationId} ${b.stationId} ${end.kind} ${way?.seconds} ${way?.legs}")
            }
        }
    }

    @Test
    fun noFreeWalkBetweenStreetSides() {
        assertFalse(PlatformWalks.approved(105429, 105427))
        assertFalse(PlatformWalks.approved(105427, 105429))
    }
}
