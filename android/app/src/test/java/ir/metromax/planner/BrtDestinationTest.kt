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

    private fun at(id: Int) =
        ref.network.stationById.getValue(id).let { Place(it.nameFa, it.lat!!, it.lon!!, it.id) }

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
            assertTrue(BrtPlatforms.access(place.s).containsAll(listOf(place.s, closer)))
            assertEquals(listOf(closer), BrtPlatforms.access(closer))
        }
        assertTrue(added.any { it.n.contains("مهرگان") && it.s == 103415 && it.p == 103417 })
        assertTrue(added.any { it.n.contains("گمنام") && it.s == 105579 && it.p == 105581 })
        assertTrue(added.any { it.n.contains("قیام") && it.s == 105175 && it.p == 105177 })
    }

    @Test
    fun logicalDestinationMayFinishOnEitherPlatform() {
        val fromB = requireNotNull(planner.plan(at(105429), at(105427), 12 * 3600))
        val last = fromB.rides.lastOrNull()?.stations?.last() ?: 105429
        assertTrue(last == 105427 || last == 105429)
        val explicit = requireNotNull(planner.plan(at(105429), Place("x", 0.0, 0.0, 105429), 12 * 3600))
        assertEquals(105429, explicit.rides.lastOrNull()?.stations?.last() ?: 105429)
    }

    @Test
    fun trackerTreatsSiblingArrivalAsLogicalDestinationOnly() {
        val tracker = TripTracker(requireNotNull(ref.brt))
        tracker.start(Trip(105427, originId = 105429), 105429)
        val events = tracker.onArrived(105429)
        assertTrue(events.any { it is TripEvent.DestinationReached && it.destinationId == 105427 })
        val pinned = TripTracker(requireNotNull(ref.brt))
        pinned.start(Trip(105429, originId = 105427), 105427)
        val other = pinned.onArrived(105427)
        assertFalse(other.any { it is TripEvent.DestinationReached })
    }

    @Test
    fun noFreeWalkBetweenStreetSides() {
        assertFalse(PlatformWalks.approved(105429, 105427))
        assertFalse(PlatformWalks.approved(105427, 105429))
    }
}
