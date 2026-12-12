package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewportMathTest {
    private val screen = Size(1000f, 2000f)
    private val world = Rect(0f, 0f, 400f, 800f)

    @Test
    fun the_fit_scale_fills_the_screen_with_a_tenth_of_room() {
        assertEquals(
            2.25f,
            fitScale(world, screen),
            1e-4f
        )                  // min(1000/400, 2000/800)=2.5, x0.9
        assertEquals(0f, fitScale(world, Size.Zero), 0f)
    }

    @Test
    fun a_pan_can_take_the_top_edge_to_the_middle_of_the_screen_and_no_further() {
        val scale = 2f
        val far = clampView(Offset(0f, 99_999f), scale, screen, world)
        assertEquals(
            screen.height / 2 - world.top * scale,
            far.y,
            1e-3f
        )   // the map's top edge sits at the screen's middle
        val back = clampView(Offset(0f, -99_999f), scale, screen, world)
        assertEquals(screen.height / 2 - world.bottom * scale, back.y, 1e-3f) // its bottom edge too
    }

    @Test
    fun left_and_right_follow_the_same_rule() {
        val scale = 2f
        assertEquals(
            screen.width / 2 - world.left * scale,
            clampView(Offset(99_999f, 0f), scale, screen, world).x,
            1e-3f
        )
        assertEquals(
            screen.width / 2 - world.right * scale,
            clampView(Offset(-99_999f, 0f), scale, screen, world).x,
            1e-3f
        )
    }

    @Test
    fun an_offset_inside_the_range_is_left_alone() {
        val inside = Offset(-120f, -300f)
        assertEquals(inside, clampView(inside, 2f, screen, world))
    }

    @Test
    fun the_union_holds_both_rectangles() {
        val u = unionOf(Rect(0f, 0f, 10f, 10f), Rect(-5f, 4f, 7f, 30f))
        assertEquals(Rect(-5f, 0f, 10f, 30f), u)
    }

    @Test
    fun zooming_keeps_the_screen_centre_on_the_same_world_point() {
        val center = Offset(500f, 1000f)
        val offset = Offset(100f, 200f)
        val worldAtCentre = (center - offset) / 1.5f
        zoomBy(2f, screen, 0.1f, 10f, 1.5f, offset) { newScale, newOffset ->
            assertEquals(3f, newScale, 1e-4f)
            val after = (center - newOffset) / newScale
            assertEquals(worldAtCentre.x, after.x, 1e-3f)
            assertEquals(worldAtCentre.y, after.y, 1e-3f)
        }
    }

    @Test
    fun the_zoom_respects_its_limits() {
        zoomBy(100f, screen, 0.5f, 4f, 1f, Offset.Zero) { s, _ -> assertEquals(4f, s, 0f) }
        zoomBy(0.001f, screen, 0.5f, 4f, 1f, Offset.Zero) { s, _ -> assertEquals(0.5f, s, 0f) }
    }

    @Test
    fun the_followed_point_sits_two_thirds_down_the_screen() {
        val offset = followOffset(Offset(10f, 20f), 3f, screen)
        val onScreen = offset + Offset(10f, 20f) * 3f
        assertEquals(screen.width / 2, onScreen.x, 1e-3f)
        assertEquals(screen.height * 2f / 3f, onScreen.y, 1e-3f)
        assertTrue(onScreen.y > screen.height / 2)
    }

    @Test
    fun a_city_map_zooms_out_over_its_whole_street_box_when_that_is_wider_than_the_network() {
        // Shiraz: the network fills the screen at 0.20; its street box needs 0.05.
        assertEquals(0.05f, minZoom(geographic = true, fitScale = 0.20f, panBoxScale = 0.05f), 0f)
        // A network wider than its box (Tehran with Karaj and Parand) keeps its own limit.
        assertEquals(0.02f, minZoom(geographic = true, fitScale = 0.02f, panBoxScale = 0.05f), 0f)
        // The schematic map and a screen without a size keep the network's.
        assertEquals(0.20f, minZoom(geographic = false, fitScale = 0.20f, panBoxScale = 0.05f), 0f)
        assertEquals(0.20f, minZoom(geographic = true, fitScale = 0.20f, panBoxScale = 0f), 0f)
    }
}

