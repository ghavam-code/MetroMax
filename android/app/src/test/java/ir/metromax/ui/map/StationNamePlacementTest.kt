package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

/** Check that the gap is measured from the nearest text edge, even for long Persian names. */
class StationNamePlacementTest {
    @Test
    fun deepZoomKeepsTheSameScreenOffsetAroundTheStation() {
        val station = Offset(400f, 950f)
        for (delta in listOf(Offset(-975f, -120f), Offset(175f, -120f), Offset(-120f, -415f))) {
            val label = LabelPlacement(station + delta, 0f, Size.Zero, androidx.compose.ui.geometry.Rect.Zero)
            assertEquals(label.origin, label.anchoredOrigin(station, 1f))
            for (zoom in listOf(2f, 4f, 8f)) {
                assertEquals(delta, (label.anchoredOrigin(station, 1f / zoom) - station) * zoom)
            }
        }
    }

    @Test
    fun ordinaryAndTransferStationsUseTheirOwnClearance() {
        val points = mapOf(1 to Offset.Zero, 2 to Offset(0f, 2000f))
        val placer = LabelPlacer(points, emptyList(), { if (it == 2) 255f else 175f }, 130f)
        val labels = placer.place(points.mapValues { Size(800f, 240f) }, listOf(1, 2))
        assertEquals(175f, labels.getValue(1).origin.x, 0.01f)
        assertEquals(255f, labels.getValue(2).origin.x, 0.01f)
    }

    @Test
    fun westLabelEndsAtSameGapRegardlessOfWidth() {
        val points = mapOf(1 to Offset.Zero, 2 to Offset(180f, 0f))
        val placer = LabelPlacer(points, emptyList(), { 175f }, 130f)
        for (width in listOf(500f, 900f)) {
            val label = placer.place(mapOf(1 to Size(width, 240f)), listOf(1)).getValue(1)
            assertEquals(0f, label.origin.x + label.plate.right, 0.01f)
            assertEquals(-175f, label.origin.x + width, 0.01f)
        }
    }

    @Test
    fun plateReachesStationCentreFromRightAndAbove() {
        val points = mapOf(1 to Offset.Zero)
        fun place(end: Offset) = LabelPlacer(points, listOf(Offset.Zero to end), { 175f }, 130f)
            .place(mapOf(1 to Size(850f, 290f)), listOf(1)).getValue(1)

        val right = place(Offset(0f, 1500f))
        assertEquals(Offset.Zero, right.origin + right.plate.centerLeft)
        val above = place(Offset(1500f, 0f))
        assertEquals(Offset.Zero, above.origin + above.plate.bottomCenter)
    }
}
