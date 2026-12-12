package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import ir.metromax.engine.ReplayTest
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The map's per-gesture work on the real network, without a phone: building the geometry, and the arithmetic and the
 * station hit-test that a pan, a zoom and a tap run for every touch event. Frame times need a device
 * (`tools/perf_phone.py`); this only proves the computation is nowhere near a frame's budget. Skipped without the
 * shipped reference database.
 */
class MapLoadTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")

    @Test
    fun aHiddenBoardingStopCannotTurnTheBusLegIntoAWalkToTheDestination() {
        val ref = ReplayTest().loadReferenceForTmp()
        val way = ir.metromax.planner.PlannedWay(
            listOf(
                ir.metromax.planner.Leg.Walk("transfer", "platform", 50, 60),
                ir.metromax.planner.Leg.Ride("bus", listOf(5062, 5064), 0, 60),
            )
        )
        val geometry = MapGeometry(ref.metro!!, ref.mapPlane, geographic = true)
        val start = ir.metromax.planner.Place("start", 35.6, 51.4)
        val end = ir.metromax.planner.Place("end", 35.7, 51.5)
        val drawn = ir.metromax.ui.trip.WayOnMap.of(way, geometry, start, end)
        assertTrue(drawn.overlay.walks.isEmpty())
    }

    @Test
    fun gesture_arithmetic_stays_far_below_a_frame() {
        assumeTrue(File(repo, "android/app/src/main/assets/database/metro.db").exists())
        val ref = ReplayTest().loadReferenceForTmp()
        val buildStart = System.nanoTime()
        val geometry = MapGeometry(ref.network, ref.mapPlane, geographic = true)
        val buildMs = (System.nanoTime() - buildStart) / 1e6
        val size = Size(1080f, 2400f)
        val bounds = geometry.bounds
        val scale = fitScale(bounds, size)
        assertTrue(scale > 0f)

        var offset = Offset(size.width / 2, size.height / 2) - bounds.center * scale
        var s = scale
        val gestures = 20_000
        val gestureStart = System.nanoTime()
        for (i in 0 until gestures) {
            val factor = if (i % 2 == 0) 1.05f else 1 / 1.05f
            zoomBy(factor, size, scale * 0.5f, scale * 60f, s, offset) { newScale, newOffset ->
                s = newScale; offset = newOffset
            }
            offset =
                clampView(offset + Offset(((i % 7) - 3) * 9f, ((i % 5) - 2) * 9f), s, size, bounds)
        }
        val gestureMs = (System.nanoTime() - gestureStart) / 1e6 / gestures

        val tap = Offset(540f, 1200f)
        val hits = 5_000
        val hitStart = System.nanoTime()
        var found = 0
        repeat(hits) {
            val hit = geometry.points.minByOrNull { (_, p) -> (p * s + offset - tap).getDistance() }
            if (hit != null) found++
        }
        val hitMs = (System.nanoTime() - hitStart) / 1e6 / hits
        println(
            "map: geometry %.0f ms, %d points, a pan or zoom %.4f ms, one tap hit-test %.4f ms".format(
                buildMs,
                geometry.points.size,
                gestureMs,
                hitMs
            )
        )
        assertTrue(found == hits)
        assertTrue("building the geometry took $buildMs ms", buildMs < 3_000)
        assertTrue("a pan or zoom took $gestureMs ms", gestureMs < 1.0)
        assertTrue("a hit-test took $hitMs ms", hitMs < 2.0)
    }
}
