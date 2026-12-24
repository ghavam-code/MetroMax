package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LabelScreenFitTest {
    private val clip = Rect(0f, 0f, 400f, 800f)
    private val plate = Rect(0f, 0f, 120f, 28f)
    private val station = Offset(40f, 400f)

    @Test
    fun an_inside_label_does_not_move() {
        val origin = Offset(80f, 200f)
        val fitted = LabelScreenFit.fittedOrigin(origin, 0f, plate, 1f, clip, station)
        assertEquals(origin, fitted)
    }

    @Test
    fun a_label_past_the_left_edge_moves_in_by_the_overflow() {
        val origin = Offset(-30f, 200f)
        val fitted = LabelScreenFit.fittedOrigin(origin, 0f, plate, 1f, clip, Offset(10f, 214f))
        val box = LabelScreenFit.bounds(fitted, 0f, plate, 1f)
        assertEquals(0f, box.left, 0.01f)
        assertEquals(origin.y, fitted.y, 0.01f)
        assertTrue(fitted.x > origin.x)
    }

    @Test
    fun a_label_past_the_right_edge_moves_in_by_the_overflow() {
        val origin = Offset(340f, 200f)
        val fitted = LabelScreenFit.fittedOrigin(origin, 0f, plate, 1f, clip, Offset(360f, 214f))
        val box = LabelScreenFit.bounds(fitted, 0f, plate, 1f)
        assertEquals(400f, box.right, 0.01f)
        assertTrue(fitted.x < origin.x)
    }

    @Test
    fun a_label_past_the_top_edge_moves_in() {
        val origin = Offset(80f, -12f)
        val fitted = LabelScreenFit.fittedOrigin(origin, 0f, plate, 1f, clip, Offset(90f, 8f))
        val box = LabelScreenFit.bounds(fitted, 0f, plate, 1f)
        assertEquals(0f, box.top, 0.01f)
    }

    @Test
    fun a_label_past_the_bottom_edge_moves_in() {
        val origin = Offset(80f, 790f)
        val fitted = LabelScreenFit.fittedOrigin(origin, 0f, plate, 1f, clip, Offset(90f, 792f))
        val box = LabelScreenFit.bounds(fitted, 0f, plate, 1f)
        assertEquals(800f, box.bottom, 0.01f)
    }

    @Test
    fun a_label_in_the_corner_moves_in_on_both_axes() {
        val origin = Offset(-20f, -10f)
        val fitted = LabelScreenFit.fittedOrigin(origin, 0f, plate, 1f, clip, Offset(4f, 4f))
        val box = LabelScreenFit.bounds(fitted, 0f, plate, 1f)
        assertEquals(0f, box.left, 0.01f)
        assertEquals(0f, box.top, 0.01f)
    }

    @Test
    fun a_turned_label_uses_its_rotated_box_not_the_unrotated_width() {
        val origin = Offset(-8f, 120f)
        val unrotated = LabelScreenFit.bounds(origin, 0f, plate, 1f)
        val turned = LabelScreenFit.bounds(origin, 45f, plate, 1f)
        assertTrue(turned.left < unrotated.left || turned.width != unrotated.width)
        val fitted = LabelScreenFit.fittedOrigin(origin, 45f, plate, 1f, clip, Offset(12f, 130f))
        val box = LabelScreenFit.bounds(fitted, 45f, plate, 1f)
        assertTrue(box.left >= -0.01f)
        assertTrue(box.right <= 400.01f)
        assertTrue(box.top >= -0.01f)
        assertTrue(box.bottom <= 800.01f)
    }

    @Test
    fun a_negative_forty_five_degree_label_is_kept_inside() {
        val origin = Offset(360f, 40f)
        val fitted = LabelScreenFit.fittedOrigin(origin, -45f, plate, 1f, clip, Offset(350f, 50f))
        val box = LabelScreenFit.bounds(fitted, -45f, plate, 1f)
        assertTrue(box.left >= -0.01f)
        assertTrue(box.right <= 400.01f)
        assertTrue(box.top >= -0.01f)
        assertTrue(box.bottom <= 800.01f)
    }

    @Test
    fun persian_and_long_english_plates_share_the_same_fit() {
        val persian = Rect(0f, 0f, 70f, 24f)
        val english = Rect(0f, 0f, 220f, 24f)
        val origin = Offset(-40f, 300f)
        for (size in listOf(persian, english)) {
            val fitted = LabelScreenFit.fittedOrigin(origin, 0f, size, 1f, clip, Offset(8f, 312f))
            val box = LabelScreenFit.bounds(fitted, 0f, size, 1f)
            assertTrue(box.left >= -0.01f)
            assertTrue(box.right <= 400.01f)
        }
    }

    @Test
    fun small_and_large_scales_keep_the_plate_inside() {
        val origin = Offset(-10f, 100f)
        for (scale in listOf(0.4f, 1f, 2.5f)) {
            val fitted = LabelScreenFit.fittedOrigin(origin, 45f, plate, scale, clip, Offset(20f, 110f))
            val box = LabelScreenFit.bounds(fitted, 45f, plate, scale)
            assertTrue("scale $scale left ${box.left}", box.left >= -0.05f)
            assertTrue("scale $scale right ${box.right}", box.right <= 400.05f)
        }
    }

    @Test
    fun a_zero_canvas_leaves_the_origin_alone() {
        val origin = Offset(-20f, 10f)
        assertEquals(origin, LabelScreenFit.fittedOrigin(origin, 0f, plate, 1f, Rect.Zero, station))
    }

    @Test
    fun a_tiny_canvas_centres_a_plate_that_cannot_fit() {
        val origin = Offset(-20f, 10f)
        val tiny = Rect(0f, 0f, 20f, 20f)
        val fitted = LabelScreenFit.fittedOrigin(origin, 0f, plate, 1f, tiny, Offset(4f, 10f))
        val box = LabelScreenFit.bounds(fitted, 0f, plate, 1f)
        assertEquals(tiny.center.x, box.center.x, 0.05f)
        assertEquals(tiny.center.y, box.center.y, 0.05f)
    }

    @Test
    fun a_plate_larger_than_the_canvas_is_centred() {
        val huge = Rect(0f, 0f, 500f, 40f)
        val origin = Offset(-80f, 200f)
        val fitted = LabelScreenFit.fittedOrigin(origin, 0f, huge, 1f, clip, Offset(20f, 220f))
        val box = LabelScreenFit.bounds(fitted, 0f, huge, 1f)
        assertEquals(clip.center.x, box.center.x, 0.05f)
    }

    @Test
    fun a_fully_offscreen_label_is_not_pulled_in() {
        val origin = Offset(-400f, -400f)
        val fitted = LabelScreenFit.fittedOrigin(origin, 45f, plate, 1f, clip, Offset(-360f, -360f))
        assertEquals(origin, fitted)
    }

    @Test
    fun fitting_twice_does_not_move_the_label_again() {
        val origin = Offset(-25f, 18f)
        val once = LabelScreenFit.fittedOrigin(origin, -45f, plate, 1.2f, clip, Offset(6f, 30f))
        val twice = LabelScreenFit.fittedOrigin(once, -45f, plate, 1.2f, clip, Offset(6f, 30f))
        assertEquals(once.x, twice.x, 0.01f)
        assertEquals(once.y, twice.y, 0.01f)
    }

    @Test
    fun nan_and_infinite_inputs_do_not_produce_a_bad_origin() {
        val origin = Offset(12f, 34f)
        val bad = LabelScreenFit.fittedOrigin(Offset(Float.NaN, 10f), 0f, plate, 1f, clip, station)
        assertTrue(bad.x.isNaN())
        val inf = LabelScreenFit.fittedOrigin(origin, 0f, plate, Float.POSITIVE_INFINITY, clip, station)
        assertEquals(origin, inf)
        val again = LabelScreenFit.fittedOrigin(origin, 45f, plate, 1f, clip, station)
        val third = LabelScreenFit.fittedOrigin(origin, 45f, plate, 1f, clip, station)
        assertEquals(again, third)
        assertTrue(again.x.isFinite() && again.y.isFinite())
    }

    @Test
    fun many_edge_cases_stay_inside_or_unmoved() {
        val angles = floatArrayOf(0f, 45f, -45f)
        val scales = floatArrayOf(0.5f, 1f, 1.8f)
        val origins = listOf(
            Offset(-50f, 100f), Offset(380f, 100f), Offset(50f, -20f), Offset(50f, 790f),
            Offset(-30f, -30f), Offset(390f, 790f), Offset(120f, 200f), Offset(-200f, -200f),
        )
        for (angle in angles) for (scale in scales) for (origin in origins) {
            val stationAt = origin + Offset(16f, 10f)
            val fitted = LabelScreenFit.fittedOrigin(origin, angle, plate, scale, clip, stationAt)
            assertTrue(fitted.x.isFinite() && fitted.y.isFinite())
            val box = LabelScreenFit.bounds(fitted, angle, plate, scale)
            val moved = abs(fitted.x - origin.x) > 0.01f || abs(fitted.y - origin.y) > 0.01f
            if (moved) {
                if (box.width < clip.width) {
                    assertTrue(box.left >= -0.05f)
                    assertTrue(box.right <= clip.right + 0.05f)
                }
                if (box.height < clip.height) {
                    assertTrue(box.top >= -0.05f)
                    assertTrue(box.bottom <= clip.bottom + 0.05f)
                }
            }
        }
    }

    @Test
    fun the_visible_clip_accounts_for_the_recording_pad() {
        val clip = LabelScreenFit.visibleClip(40f, 1f, Offset.Zero, 400f, 800f)
        assertEquals(40f, clip.left, 0.01f)
        assertEquals(40f, clip.top, 0.01f)
        assertEquals(440f, clip.right, 0.01f)
        assertEquals(840f, clip.bottom, 0.01f)
    }
}
