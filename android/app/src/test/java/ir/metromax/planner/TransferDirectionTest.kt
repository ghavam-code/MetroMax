package ir.metromax.planner

import ir.metromax.engine.ReplayTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** One-way reviewed walks must change the planner graph, not only PlatformWalks.approved. */
class TransferDirectionTest {
    private val ref = ReplayTest().loadReferenceForTmp()
    private val noon = 12 * 3600
    private fun planner() = TripPlanner(ref.network, ref.lineTimes)
    private val asset = File(
        System.getProperty("metromax.repo") ?: "../..",
        "android/app/src/main/assets/database/brt_transfers.csv",
    )

    @After
    fun restore() {
        PlatformWalks.install(asset.readText())
    }

    private fun at(id: Int) =
        ref.network.stationById.getValue(id).let { Place(it.nameFa, it.lat!!, it.lon!!, it.id) }

    @Test
    fun exitOnlyAllowsMetroToPlatformAndEnterOnlyTheReverse() {
        PlatformWalks.install(
            """
            metro_id,platform_id,line_id,direction,walk_m,walk_s,enter,exit,valid,note
            142,105429,brt-3,B,115.09,92,0,1,1,exit only
            """.trimIndent()
        )
        val planner = planner()
        val out = planner.plan(at(142), at(105429), noon)
        assertNotNull(out)
        assertEquals(92, out!!.legs.filterIsInstance<Leg.Walk>().first { it.meters > 0 }.seconds)
        assertNull(planner.plan(at(105429), at(142), noon))
    }

    @Test
    fun enterOnlyDoesNotOpenTheOppositeWalk() {
        PlatformWalks.install(
            """
            metro_id,platform_id,line_id,direction,walk_m,walk_s,enter,exit,valid,note
            142,105429,brt-3,B,115.09,77,1,0,1,enter only
            """.trimIndent()
        )
        val planner = planner()
        val back = planner.plan(at(105429), at(142), noon)
        assertNotNull(back)
        assertEquals(77, back!!.legs.filterIsInstance<Leg.Walk>().first { it.meters > 0 }.seconds)
        assertNull(planner.plan(at(142), at(105429), noon))
    }

    @Test
    fun neitherDirectionAndInvalidStayClosed() {
        PlatformWalks.install(
            """
            metro_id,platform_id,line_id,direction,walk_m,walk_s,enter,exit,valid,note
            142,105429,brt-3,B,115.09,92,0,0,1,closed
            142,105427,brt-3,R,124.32,99,1,1,0,invalid
            """.trimIndent()
        )
        val planner = planner()
        assertNull(planner.plan(at(142), at(105429), noon))
        assertNull(planner.plan(at(105429), at(142), noon))
        assertNull(planner.plan(at(142), at(105427), noon))
    }

    @Test
    fun bothDirectionsKeepRecordedWalkSeconds() {
        PlatformWalks.install(asset.readText())
        val planner = planner()
        val out = planner.plan(at(142), at(105429), noon)
        val back = planner.plan(at(105429), at(142), noon)
        assertNotNull(out)
        assertNotNull(back)
        assertTrue(out!!.legs.filterIsInstance<Leg.Walk>().any { it.seconds == 92 })
        assertTrue(back!!.legs.filterIsInstance<Leg.Walk>().any { it.seconds == 92 })
    }
}
