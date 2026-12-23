package ir.metromax.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

/**
 * What the person sees of the map and how a gesture or a button changes it: the zoom ([scale], pixels per world unit;
 * 0 = not fitted yet), where the world's origin is on screen ([offset]), whether the view follows the marker
 * ([follow]) and whether names are on ([showNames]). [MetroMap] holds one and draws from it; every transition lives
 * here (the arithmetic is in `ViewportMath`), so it can be tried without a screen (`MapViewStateTest`).
 *
 * Only [showNames] survives the activity being recreated: the zoom and the position are fitted afresh, and following
 * starts on, as before.
 */
@Stable
class MapViewState(showNames: Boolean = true) {
    /** The map's size on screen, in pixels (set when it is laid out). */
    var size by mutableStateOf(Size.Zero)

    /** Where the map starts below the window's top edge. */
    var canvasTop by mutableFloatStateOf(0f)
    var scale by mutableFloatStateOf(0f)
    var offset by mutableStateOf(Offset.Zero)
    /** Manual navigation pauses the camera without changing the person's preference. */
    var followEnabled by mutableStateOf(true)
    var follow by mutableStateOf(true)
    var showNames by mutableStateOf(showNames)

    private var city: Any? = null

    /** Another city is another set of stations: the view is fitted afresh. Called on every composition. */
    fun showCity(key: Any) {
        if (key == city) return
        city = key
        scale = 0f
        offset = Offset.Zero
    }

    /** The first view, once the screen has a size. */
    fun open(placement: ViewPlacement) {
        scale = placement.scale
        offset = placement.offset
    }

    /** Switching between the schematic and the city map: fitted afresh, following again. */
    fun refit() {
        scale = 0f
        follow = followEnabled
    }

    /** A pinch and pan of the fingers around [centroid]; the view stops following. [offsetNow] is where the map is drawn now. */
    fun panZoom(centroid: Offset, pan: Offset, zoom: Float, offsetNow: Offset, limits: ViewLimits) {
        val old = scale
        if (old <= 0f) return
        val newScale = (old * zoom).coerceIn(limits.min, limits.max)
        // Zoom around the fingers, then apply the pan.
        offset = clampView(
            centroid - (centroid - offsetNow) * (newScale / old) + pan,
            newScale,
            size,
            limits.panBounds
        )
        scale = newScale
        if (pan != Offset.Zero || zoom != 1f) follow = false
    }

    /** Double tap: zoom in twice as far around the finger. */
    fun doubleTap(tap: Offset, offsetNow: Offset, limits: ViewLimits) {
        val old = scale
        if (old <= 0f) return
        val newScale = (old * 2f).coerceIn(limits.min, limits.max)
        offset =
            clampView(tap - (tap - offsetNow) * (newScale / old), newScale, size, limits.panBounds)
        scale = newScale
        follow = false
    }

    /** The zoom buttons: by [factor] around the centre of the screen. */
    fun zoom(factor: Float, offsetNow: Offset, limits: ViewLimits) =
        zoomBy(factor, size, limits.min, limits.max, scale, offsetNow) { s, o ->
            scale = s; offset = clampView(o, s, size, limits.panBounds)
        }

    /** Zooms in until names can be read (at [readableScale]) when the map is zoomed out further than that. */
    fun zoomToReadable(readableScale: Float, offsetNow: Offset, limits: ViewLimits) {
        if (scale > 0f && scale < readableScale) zoom(readableScale / scale, offsetNow, limits)
    }

    /** The names button: names on while zoomed far out also zooms in until they can be read. */
    fun toggleNames(readableScale: Float, offsetNow: Offset, limits: ViewLimits) {
        showNames = !showNames
        if (showNames) zoomToReadable(readableScale, offsetNow, limits)
    }

    /** The whole network in view. */
    fun fitAll(fitScale: Float, bounds: Rect) {
        follow = false
        scale = fitScale
        offset = Offset(size.width / 2, size.height / 2) - bounds.center * fitScale
    }

    /** A station asked for (the live screen's search): centred, zoomed in enough to read its name. */
    fun focusOn(target: Offset, readableScale: Float, panBounds: Rect) {
        if (scale <= 0f) return
        follow = false
        scale = maxOf(scale, readableScale)
        offset = clampView(
            Offset(size.width / 2, size.height / 2) - target * scale,
            scale,
            size,
            panBounds
        )
    }

    /** Zooms in to at least [wanted] (the first fix of the position, the follow button); never zooms out. */
    fun zoomInTo(wanted: Float) {
        // Before the first fit, changing only the scale would skip [open] and leave the camera unplaced.
        if (scale <= 0f) return
        scale = scale.coerceAtLeast(wanted)
    }

    companion object {
        /** Only the names switch is kept. */
        val Saver = listSaver<MapViewState, Boolean>(
            save = { listOf(it.showNames) },
            restore = { MapViewState(showNames = it[0]) })
    }
}

/** The view state of a map (kept across rotations for the names switch only). */
@Composable
fun rememberMapViewState(): MapViewState =
    rememberSaveable(saver = MapViewState.Saver) { MapViewState() }
