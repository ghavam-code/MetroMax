package ir.metromax.planner

import ir.metromax.data.reference.BrtPlatformAsset
import ir.metromax.engine.ReplayTest
import ir.metromax.model.BrtPlatforms
import ir.metromax.model.TransitMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Production planner on the shipped directional BRT network. */
class DirectionalRoutingTest {
    private val ref = ReplayTest().loadReferenceForTmp()
    private val network = ref.network
    private val planner = TripPlanner(network, ref.lineTimes)
    private val noon = 12 * 3600

    @Before
    fun loadWalks() {
        val repo = File(System.getProperty("metromax.repo") ?: "../..")
        PlatformWalks.install(
            File(repo, "android/app/src/main/assets/database/brt_transfers.csv").readText()
        )
        BrtPlatforms.install(
            BrtPlatformAsset.parse(
                File(repo, "android/app/src/main/assets/database/brt_platforms.csv").readText()
            )
        )
    }

    private fun at(id: Int) =
        network.stationById.getValue(id).let { Place(it.nameFa, it.lat!!, it.lon!!, it.id) }

    @Test
    fun twentyDirectionalRoutesRideForwardAndNotBackward() {
        val brt = requireNotNull(ref.brt)
        assertEquals(20, brt.routes.size)
        for (route in brt.routes) {
            val ids = route.stopIds
            val way = requireNotNull(planner.plan(at(ids.first()), at(ids.last()), noon))
            val ride = way.rides.single { network.lineById[it.lineId]?.mode == TransitMode.BRT }
            assertEquals(ids, ride.stations)
            val back = planner.plan(at(ids.last()), at(ids.first()), noon)
            if (back != null) {
                val reverseRide = back.rides.firstOrNull {
                    network.lineById[it.lineId]?.mode == TransitMode.BRT
                }
                if (reverseRide != null) {
                    assertFalse(reverseRide.stations == ids.reversed() && reverseRide.lineId == ride.lineId)
                    assertTrue(reverseRide.stations.first() != ids.last() || reverseRide.stations != ids.reversed())
                }
            }
        }
        val line101 = brt.routes.filter { it.lineId == "brt-1" }
        assertEquals(setOf(27, 26), line101.map { it.stopIds.size }.toSet())
    }

    @Test
    fun mixedPlanUsesReviewedBasijWalkAndKeepsWalkTime() {
        val walkOnly = requireNotNull(planner.plan(at(105429), at(142), noon))
        val walk = walkOnly.legs.filterIsInstance<Leg.Walk>().first { it.meters > 0 }
        assertTrue(walk.meters in 1..450)
        assertEquals(92, walk.seconds)
        val way = requireNotNull(planner.plan(at(105407), at(101), noon))
        assertTrue(way.rides.any { network.lineById[it.lineId]?.mode == TransitMode.BRT })
        assertTrue(way.rides.any { network.lineById[it.lineId]?.mode == TransitMode.METRO })
        assertTrue(way.legs.filterIsInstance<Leg.Walk>().any { it.meters > 0 && it.seconds > 0 })
        assertTrue(network.linesOf(142).any { it.mode == TransitMode.METRO })
        val reachable = requireNotNull(planner.plan(at(142), at(105409), noon))
        assertTrue(reachable.legs.filterIsInstance<Leg.Walk>().any { it.meters > 0 && it.seconds > 0 })
        assertTrue(reachable.rides.any { it.lineId == "brt-3" && it.stations.contains(105409) })
        // 105407 is a logical stop: either platform may be the exit, but no unreviewed walk is added.
        assertFalse(PlatformWalks.approved(142, 105407))
        val toLogical = planner.plan(at(142), at(105407), noon)
        if (toLogical != null) {
            val last = toLogical.rides.lastOrNull()?.stations?.last()
            assertTrue(last == null || last in BrtPlatforms.platforms(105407))
        }
    }

    @Test
    fun unreviewedNearbyMetroDoesNotWalkOntoBrt() {
        assertFalse(PlatformWalks.approved(112, 105429))
        val nearby = network.stationById[112] ?: return
        val brt = network.stations.first { network.isBrtStation(it.id) && it.nameFa.contains("نصر") }
        val way = planner.plan(at(nearby.id), at(brt.id), noon)
        if (way != null) {
            val walkedToBrt = way.legs.filterIsInstance<Leg.Walk>().any { it.meters in 1..50 } &&
                way.rides.none { network.lineById[it.lineId]?.mode == TransitMode.METRO }
            assertFalse(walkedToBrt)
        }
    }

    @Test
    fun geographicHospitalStartBoardsBrtThenCanReachAzadegan() {
        val busStop = network.stationById.getValue(105407)
        val destination = network.stationById.getValue(101)
        val from = Place("", busStop.lat!! + 0.0027, busStop.lon!!)
        val target = Place(destination.nameFa, destination.lat!!, destination.lon!!, destination.id)
        val way = requireNotNull(planner.plan(from, target, 18 * 3600 + 28 * 60))
        val legs = way.tripLegs { network.lineById[it]?.mode }
        assertEquals(TransitMode.BRT, legs.first().mode)
        assertEquals(TransitMode.METRO, legs.last().mode)
        assertTrue(legs.last().stationIds.contains(142))
        assertEquals(101, legs.last().stationIds.last())
        assertNotNull(way.legs.filterIsInstance<Leg.Walk>().firstOrNull())
    }
}
