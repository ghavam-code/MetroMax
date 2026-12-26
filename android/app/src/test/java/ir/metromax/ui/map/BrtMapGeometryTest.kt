package ir.metromax.ui.map

import ir.metromax.data.reference.ReferenceBuilder
import ir.metromax.engine.ReplayTest
import ir.metromax.model.City
import ir.metromax.model.TrackKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The shipped directional BRT courses are the ones the city map draws. */
class BrtMapGeometryTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")
    private val db = File(repo, "android/app/src/main/assets/database/metro.db")

    @Test
    fun directionalCorridorsKeepSeparatePlatformsAndRealCourses() {
        assumeTrue(db.exists())
        val ref = ReplayTest().loadReferenceForTmp()
        val network = ref.network
        val geometry = MapGeometry(network, ref.mapPlane, geographic = true)
        val brt = requireNotNull(ref.brt)
        assertEquals(20, brt.routes.size)
        val mahallatiB = 105429
        val mahallatiR = 105427
        assertTrue(geometry.points.getValue(mahallatiB) != geometry.points.getValue(mahallatiR))
        val hop = TrackKey("brt-1", minOf(brt.routes.first { it.id == "brt-1:B" }.stopIds[0],
            brt.routes.first { it.id == "brt-1:B" }.stopIds[1]),
            maxOf(brt.routes.first { it.id == "brt-1:B" }.stopIds[0],
                brt.routes.first { it.id == "brt-1:B" }.stopIds[1]))
        assertTrue(network.geoBends[hop].orEmpty().isNotEmpty())
        val drawn = geometry.segments.filter { it.brt && it.lineId == "brt-1" }
        assertTrue(drawn.isNotEmpty())
        assertTrue(drawn.any { it.via.isNotEmpty() })
        val line101 = brt.routes.filter { it.lineId == "brt-1" }
        assertEquals(setOf(27, 26), line101.map { it.stopIds.size }.toSet())
        assertTrue(network.search("101").any { network.isBrtStation(it.id) })
        assertTrue(network.search("BRT1").any { network.isBrtStation(it.id) })
        assertTrue(network.search("Mahallati").isNotEmpty() || network.search("محلاتی").isNotEmpty())
        // City cut still has Tehran BRT; other cities keep their metro maps.
        val tehran = ReferenceBuilder.build(ReplayTest().shippedRows(), City.TEHRAN)
        assertTrue(tehran.brt!!.routes.size == 20)
    }
}
