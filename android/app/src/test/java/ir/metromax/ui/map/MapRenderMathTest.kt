package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class MapRenderMathTest {
    @Test
    fun dragUsesPaddingWithoutMovingTheActualStation() {
        val pad = 150f
        val point = Offset(341f, -920f)
        val anchors = mutableSetOf<Offset>()
        for (i in -1000..1000) {
            val camera = Offset(i.toFloat(), -i.toFloat())
            val anchor = renderAnchor(camera, pad)
            anchors += anchor
            val translation = camera - anchor
            assertTrue(abs(translation.x) <= pad && abs(translation.y) <= pad)
            assertEquals(point + camera, point + anchor + translation)
        }
        assertEquals(7, anchors.size)
        assertEquals(point, renderAnchor(point, 0f))
    }

    @Test
    fun repeatedPansKeepTheSharedViewportAndNeverExposeAnEdge() {
        var anchor = Offset.Zero
        var changes = 0
        repeat(3) {
            for (x in (0..220) + (220 downTo 0)) {
                val point = Offset(x.toFloat(), 0f)
                val next = sharedAnchor(anchor, point, 150f)
                if (next != anchor) changes++
                assertTrue(abs(next.x - x) <= 150f)
                anchor = next
            }
        }
        assertEquals(1, changes)
        val far = Offset(-1000f, 520f)
        assertEquals(far, sharedAnchor(anchor, far, 150f))
        assertEquals(far, sharedAnchor(anchor, far, 0f))
    }

    @Test
    fun roadsAreReusedOnlyWithinTheReservedMargin() {
        val origin = Offset(-250f, 130f)
        assertTrue(coversPan(origin, origin + Offset(59f, -59f), 100f))
        assertFalse(coversPan(origin, origin + Offset(-61f, 0f), 100f))
        assertFalse(coversPan(origin, origin + Offset(0f, 61f), 100f))
    }

    @Test
    fun cullingKeepsCrossingsAndEdgeContacts() {
        val view = Rect(0f, 0f, 100f, 100f)
        assertTrue(view.intersectsTrack(Rect(-50f, 10f, 200f, 10f)))
        assertTrue(view.intersectsTrack(Rect(100f, -20f, 100f, 120f)))
        assertFalse(view.intersectsTrack(Rect(101f, 10f, 101f, 20f)))
    }

    @Test
    fun zoomKeepsTheTappedWorldPointInPlaceInBothDirections() {
        val pivot = Offset(640f, 780f)
        val world = Offset(350f, -250f)
        val a = ViewPlacement(0.25f, pivot - world * 0.25f)
        val b = ViewPlacement(4f, pivot - world * 4f)
        for ((from, to) in listOf(a to b, b to a)) {
            assertEquals(from, cameraAt(from, to, 0f))
            assertEquals(to, cameraAt(from, to, 1f))
            assertEquals(1f, cameraAt(from, to, 0.5f).scale, 0.0001f)
            for (step in 0..100) {
                val frame = cameraAt(from, to, step / 100f)
                assertTrue((world * frame.scale + frame.offset - pivot).getDistance() < 0.001f)
                val recorded = recordingScale(frame.scale, 0.25f)
                assertTrue(frame.scale / recorded in 1f..1.75f)
            }
        }
    }

    @Test
    fun searchAtSameZoomCanBeInterruptedAndRetargeted() {
        val a = ViewPlacement(1f, Offset.Zero)
        val b = ViewPlacement(1f, Offset(320f, -720f))
        val current = cameraAt(a, b, 0.5f)
        assertEquals(Offset(160f, -360f), current.offset)
        assertEquals(current, cameraAt(current, a, 0f))
        assertEquals(a, cameraAt(current, a, 1f))
    }
}
