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
 * The names switch, zoom, position and following survive leaving the screen and coming back.
 * A new city, a zero scale or a broken camera is fitted afresh.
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
    private var restoredCity: String? = null
    /** A restored camera must not be zoomed in again by the first follow fix. */
    var holdCamera: Boolean = false
        private set

    /** Another city is another set of stations: the view is fitted afresh. Called on every composition. */
    fun showCity(key: Any) {
        if (key == city) return
        if (city == null && restoredCity != null && key.toString() == restoredCity && cameraValid()) {
            city = key
            restoredCity = null
            return
        }
        city = key
        restoredCity = null
        holdCamera = false
        scale = 0f
        offset = Offset.Zero
    }

    internal fun cityToken(): String = city?.toString() ?: restoredCity.orEmpty()

    internal fun restoreCity(token: String) {
        restoredCity = token.ifEmpty { null }
    }

    internal fun cameraValid(): Boolean =
        scale.isFinite() && scale > 0f && offset.x.isFinite() && offset.y.isFinite()

    fun releaseHold() {
        holdCamera = false
    }

    /** The first view, once the screen has a size. */
    fun open(placement: ViewPlacement) {
        scale = placement.scale
        offset = placement.offset
    }

    /** Switching between the schematic and the city map: fitted afresh, following again. */
    fun refit() {
        holdCamera = false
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
        holdCamera = false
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
        holdCamera = false
    }

    /** The zoom buttons: by [factor] around the centre of the screen. */
    fun zoom(factor: Float, offsetNow: Offset, limits: ViewLimits) =
        zoomBy(factor, size, limits.min, limits.max, scale, offsetNow) { s, o ->
            scale = s; offset = clampView(o, s, size, limits.panBounds); holdCamera = false
        }

    /**
     * If the screen centre is empty, move the nearest station there before a zoom-in.
     * Fit-all of Tehran leaves the centre over empty land; zooming there used to show a blank map.
     */
    fun keepStationsInView(stations: Collection<Offset>, offsetNow: Offset, limits: ViewLimits) {
        if (scale <= 0f || stations.isEmpty() || size.width <= 0f) return
        val centre = Offset(size.width / 2f, size.height / 2f)
        val world = (centre - offsetNow) / scale
        var nearest = stations.first()
        var best = Float.POSITIVE_INFINITY
        for (point in stations) {
            val d = (point - world).getDistanceSquared()
            if (d < best) {
                best = d
                nearest = point
            }
        }
        val limit = minOf(size.width, size.height) * EMPTY_CENTRE
        if (best * scale * scale <= limit * limit) return
        offset = clampView(centre - nearest * scale, scale, size, limits.panBounds)
        follow = false
        holdCamera = false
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

    fun toggleNames(
        readableScale: Float,
        offsetNow: Offset,
        limits: ViewLimits,
        stations: Collection<Offset>,
    ) {
        showNames = !showNames
        if (!showNames) return
        keepStationsInView(stations, offsetNow, limits)
        zoomToReadable(readableScale, offset, limits)
    }

    /** The whole network in view. */
    fun fitAll(fitScale: Float, bounds: Rect) {
        follow = false
        holdCamera = false
        scale = fitScale
        offset = Offset(size.width / 2, size.height / 2) - bounds.center * fitScale
    }

    /** A station asked for (the live screen's search): centred, zoomed in enough to read its name. */
    fun focusOn(target: Offset, readableScale: Float, panBounds: Rect) {
        if (scale <= 0f) return
        follow = false
        holdCamera = false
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
        if (scale <= 0f || holdCamera) return
        scale = scale.coerceAtLeast(wanted)
    }

    companion object {
        /** Names, camera and following. A previous save that only kept names still restores. */
        val Saver = listSaver<MapViewState, Any>(
            save = {
                listOf(
                    it.showNames,
                    it.scale,
                    it.offset.x,
                    it.offset.y,
                    it.follow,
                    it.followEnabled,
                    it.cityToken(),
                )
            },
            restore = { saved ->
                val names = saved.getOrNull(0) as? Boolean ?: true
                MapViewState(showNames = names).also { state ->
                    if (saved.size < 7) return@also
                    val scale = saved[1] as? Float ?: 0f
                    val ox = saved[2] as? Float ?: 0f
                    val oy = saved[3] as? Float ?: 0f
                    if (scale.isFinite() && scale > 0f && ox.isFinite() && oy.isFinite()) {
                        state.scale = scale
                        state.offset = Offset(ox, oy)
                        state.follow = saved[4] as? Boolean ?: true
                        state.followEnabled = saved[5] as? Boolean ?: true
                        state.restoreCity(saved[6] as? String ?: "")
                        state.holdCamera = true
                    }
                }
            },
        )
    }
}

/** The view state of a map. [keys] change with a new trip way, so that map is fitted again. */
@Composable
fun rememberMapViewState(vararg keys: Any?): MapViewState =
    rememberSaveable(*keys, saver = MapViewState.Saver) { MapViewState() }

/** Fraction of the shorter screen side: a station farther than this from the centre is treated as off the view. */
private const val EMPTY_CENTRE = 0.28f
