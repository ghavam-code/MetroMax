package ir.metromax.ui.map

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapViewStateTest {
    private val world = Rect(0f, 0f, 1000f, 2000f)
    private val limits = ViewLimits(min = 0.5f, max = 8f, panBounds = world)

    private fun state(scale: Float = 1f, offset: Offset = Offset.Zero) = MapViewState().apply {
        size = Size(400f, 800f)
        this.scale = scale
        this.offset = offset
    }

    @Test
    fun another_city_is_fitted_afresh_the_same_city_is_left_alone() {
        val s = state(scale = 2f, offset = Offset(30f, 40f))
        s.showCity("tehran")
        assertEquals(0f, s.scale, 0f)
        assertEquals(Offset.Zero, s.offset)
        s.scale = 3f
        s.offset = Offset(5f, 6f)
        s.showCity("tehran")
        assertEquals(3f, s.scale, 0f)
        assertEquals(Offset(5f, 6f), s.offset)
        s.showCity("mashhad")
        assertEquals(0f, s.scale, 0f)
    }

    @Test
    fun manual_navigation_keeps_the_preference_and_refit_respects_explicit_opt_out() {
        val s = state()
        s.fitAll(1f, Rect(0f, 0f, 100f, 100f))
        assertTrue(s.followEnabled)
        assertFalse(s.follow)
        s.followEnabled = false
        s.refit()
        assertFalse(s.follow)
    }

    @Test
    fun a_pinch_zooms_around_the_fingers_stops_following_and_respects_the_limits() {
        val s = state(scale = 1f, offset = Offset(100f, 100f))
        // Fingers on the world point (300, 300), which is at screen (400, 400): it stays put while zooming 2x.
        s.panZoom(Offset(400f, 400f), Offset.Zero, 2f, s.offset, limits)
        assertEquals(2f, s.scale, 0f)
        assertEquals(Offset(400f, 400f) - Offset(300f, 300f) * 2f, s.offset)
        assertFalse(s.follow)
        s.panZoom(Offset(200f, 200f), Offset.Zero, 100f, s.offset, limits)
        assertEquals(8f, s.scale, 0f)
        s.panZoom(Offset(200f, 200f), Offset.Zero, 0.0001f, s.offset, limits)
        assertEquals(0.5f, s.scale, 0f)
    }

    @Test
    fun a_gesture_that_changes_nothing_keeps_following_and_one_before_the_fit_does_nothing() {
        val s = state(scale = 1f, offset = Offset(100f, 100f))
        s.panZoom(Offset(10f, 10f), Offset.Zero, 1f, s.offset, limits)
        assertTrue(s.follow)
        val unfitted = state(scale = 0f)
        unfitted.panZoom(Offset(10f, 10f), Offset(50f, 50f), 2f, unfitted.offset, limits)
        assertEquals(0f, unfitted.scale, 0f)
        assertEquals(Offset.Zero, unfitted.offset)
        assertTrue(unfitted.follow)
    }

    @Test
    fun a_pan_never_takes_the_screen_centre_off_the_map() {
        val s = state(scale = 1f, offset = Offset.Zero)
        s.panZoom(Offset.Zero, Offset(100_000f, 100_000f), 1f, s.offset, limits)
        // The centre of the screen (200, 400) may reach the map's top-left corner and no further.
        assertEquals(Offset(200f, 400f), s.offset)
    }

    @Test
    fun a_double_tap_zooms_in_twice_as_far_around_the_finger() {
        val s = state(scale = 1f, offset = Offset(100f, 100f))
        s.doubleTap(Offset(300f, 300f), s.offset, limits)
        assertEquals(2f, s.scale, 0f)
        // The world point under the finger (200, 200) is still under it.
        assertEquals(Offset(300f, 300f), Offset(200f, 200f) * 2f + s.offset)
        assertFalse(s.follow)
        s.scale = 6f
        s.doubleTap(Offset(300f, 300f), s.offset, limits)
        assertEquals(8f, s.scale, 0f)
    }

    @Test
    fun the_zoom_buttons_keep_the_centre_of_the_screen_still() {
        val s = state(scale = 1f, offset = Offset(100f, 100f))
        s.zoom(2f, s.offset, limits)
        assertEquals(2f, s.scale, 0f)
        val centreWorldBefore = (Offset(200f, 400f) - Offset(100f, 100f)) / 1f
        assertEquals(centreWorldBefore, (Offset(200f, 400f) - s.offset) / 2f)
        assertTrue(s.follow)
    }

    @Test
    fun zooming_to_readable_zooms_in_only_when_further_out_and_fitted() {
        val s = state(scale = 1f)
        s.zoomToReadable(4f, s.offset, limits)
        assertEquals(4f, s.scale, 0.0001f)
        s.zoomToReadable(4f, s.offset, limits)
        assertEquals(4f, s.scale, 0.0001f)
        val unfitted = state(scale = 0f)
        unfitted.zoomToReadable(4f, unfitted.offset, limits)
        assertEquals(0f, unfitted.scale, 0f)
    }

    @Test
    fun empty_centre_moves_to_the_nearest_station_before_zoom() {
        val s = state(scale = 0.2f, offset = Offset(200f, 400f))
        val stations = listOf(Offset(800f, 100f), Offset(900f, 120f))
        s.keepStationsInView(stations, s.offset, limits)
        val centre = Offset(200f, 400f)
        val world = (centre - s.offset) / s.scale
        assertTrue((world - Offset(800f, 100f)).getDistance() < 1f)
    }

    @Test
    fun names_on_zoom_in_until_readable_names_off_do_not_zoom() {
        val s = state(scale = 1f)
        s.showNames = false
        s.toggleNames(4f, s.offset, limits)
        assertTrue(s.showNames)
        assertEquals(4f, s.scale, 0.0001f)
        s.scale = 1f
        s.toggleNames(4f, s.offset, limits)
        assertFalse(s.showNames)
        assertEquals(1f, s.scale, 0f)
    }

    @Test
    fun fit_all_shows_the_whole_network_centred() {
        val s = state(scale = 5f, offset = Offset(9f, 9f))
        s.fitAll(0.4f, world)
        assertEquals(0.4f, s.scale, 0f)
        assertEquals(Offset(200f, 400f) - world.center * 0.4f, s.offset)
        assertFalse(s.follow)
    }

    @Test
    fun a_station_asked_for_is_centred_and_readable_but_not_before_the_fit() {
        val s = state(scale = 1f)
        s.focusOn(Offset(500f, 1000f), readableScale = 3f, panBounds = world)
        assertEquals(3f, s.scale, 0f)
        assertEquals(Offset(200f, 400f) - Offset(500f, 1000f) * 3f, s.offset)
        assertFalse(s.follow)
        // Already closer than readable: the zoom stays.
        s.scale = 5f
        s.focusOn(Offset(500f, 1000f), readableScale = 3f, panBounds = world)
        assertEquals(5f, s.scale, 0f)
        val unfitted = state(scale = 0f)
        unfitted.focusOn(Offset(500f, 1000f), 3f, world)
        assertEquals(0f, unfitted.scale, 0f)
        assertTrue(unfitted.follow)
    }

    @Test
    fun switching_the_map_style_refits_and_follows_again() {
        val s = state(scale = 3f)
        s.follow = false
        s.refit()
        assertEquals(0f, s.scale, 0f)
        assertTrue(s.follow)
    }

    @Test
    fun zooming_in_to_the_follow_scale_never_zooms_out() {
        val s = state(scale = 1f)
        s.zoomInTo(4f)
        assertEquals(4f, s.scale, 0f)
        s.zoomInTo(2f)
        assertEquals(4f, s.scale, 0f)
        val unfitted = state(scale = 0f)
        unfitted.zoomInTo(4f)
        assertEquals(0f, unfitted.scale, 0f)
    }

    @Test
    fun camera_and_names_survive_leaving_the_screen() {
        val s = state(scale = 3f, offset = Offset(7f, 9f))
        s.showCity("tehran")
        s.scale = 3f
        s.offset = Offset(7f, 9f)
        s.showNames = false
        s.follow = false
        val saved = with(MapViewState.Saver) { SaverScope { true }.save(s) }!!
        val restored = MapViewState.Saver.restore(saved)!!
        restored.showCity("tehran")
        assertFalse(restored.showNames)
        assertFalse(restored.follow)
        assertEquals(3f, restored.scale, 0f)
        assertEquals(Offset(7f, 9f), restored.offset)
        restored.showCity("mashhad")
        assertEquals(0f, restored.scale, 0f)
    }

    @Test
    fun a_broken_saved_camera_is_fitted_afresh() {
        val restored = MapViewState.Saver.restore(
            listOf(true, 0f, 1f, 1f, true, true, "tehran")
        )!!
        assertEquals(0f, restored.scale, 0f)
        restored.zoomInTo(2f)
        assertEquals(0f, restored.scale, 0f)
    }

    // ---- the opening view

    private val bounds = Rect(-1000f, -1000f, 3000f, 5000f)
    private val core = Rect(0f, 0f, 1000f, 2000f)
    private val size = Size(400f, 800f)

    private fun open(
        geographic: Boolean,
        namesOn: Boolean = true,
        fitBounds: Rect? = null,
        startAt: Offset? = null,
        startScale: Float? = null,
        windowHeight: Int = 900,
        canvasTop: Float = 100f,
    ) = openingView(
        size,
        windowHeight,
        canvasTop,
        geographic,
        namesOn,
        fitBounds,
        bounds,
        core,
        startAt,
        startScale,
        fitScale = 0.1f,
        coreScale = 0.3f,
        readableScale = 0.5f
    )

    @Test
    fun a_trips_way_opens_whole_in_the_middle_of_the_map() {
        val way = Rect(100f, 100f, 300f, 500f)
        val p = open(geographic = true, fitBounds = way, startAt = Offset(1f, 1f), startScale = 9f)
        assertEquals(0.3f, p.scale, 0f)
        assertEquals(Offset(200f, 400f) - way.center * 0.3f, p.offset)
    }

    @Test
    fun the_city_map_opens_on_its_start_square_at_the_middle_of_the_phones_screen() {
        val p = open(geographic = true, startAt = Offset(500f, 700f), startScale = 2f)
        assertEquals(2f, p.scale, 0f)
        // The middle of the phone's screen (900 / 2) less where the map starts (100).
        assertEquals(Offset(200f, 350f) - Offset(500f, 700f) * 2f, p.offset)
    }

    @Test
    fun without_a_screen_height_the_start_square_goes_to_the_middle_of_the_map() {
        val p =
            open(geographic = true, startAt = Offset(500f, 700f), startScale = 2f, windowHeight = 0)
        assertEquals(Offset(200f, 400f) - Offset(500f, 700f) * 2f, p.offset)
    }

    @Test
    fun a_city_without_a_start_square_opens_on_its_whole_network() {
        val p = open(geographic = true)
        assertEquals(0.1f, p.scale, 0f)
        assertEquals(Offset(200f, 400f) - bounds.center * 0.1f, p.offset)
    }

    @Test
    fun the_schematic_map_opens_on_its_core_readable_when_names_are_on() {
        val on = open(geographic = false, namesOn = true)
        assertEquals(0.5f, on.scale, 0f)
        assertEquals(Offset(200f, 400f) - core.center * 0.5f, on.offset)
        val off = open(geographic = false, namesOn = false)
        assertEquals(0.3f, off.scale, 0f)
    }
}
