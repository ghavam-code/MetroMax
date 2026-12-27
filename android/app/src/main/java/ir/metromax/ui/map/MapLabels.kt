package ir.metromax.ui.map

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.theme.LocalBoard
import ir.metromax.ui.theme.Vazirmatn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.shown

private val MaxNameHeight = 20.dp

/** Placement, drawing and discovery chips must agree on the rendered edges of each name. */
internal fun stationLabelScale(boost: Boolean, brt: Boolean, geographic: Boolean): Float {
    val size = if (boost) METRO_NAME_BOOST else if (brt) BRT_NAME_SIZE else 1f
    return if (geographic) size * GEO_NAME_SIZE else size
}

/** The station names of the map, measured once, and where each goes (see [LabelPlacer]). */
internal class MapLabels(
    val textMeasurer: TextMeasurer,
    val names: Map<Int, TextLayoutResult>,
    val boldLabels: Map<Int, TextLayoutResult>,
    val boldWorldLabels: Map<Int, TextLayoutResult>,
    val metroNames: Map<Int, TextLayoutResult>,
    val worldPerTextPx: Float,
    val placements: Map<Int, LabelPlacement>,
    val placeStyle: TextStyle,
    private val geometry: MapGeometry,
    private val maxHeightPx: Float,
) {
    private val placeLayouts = HashMap<String, TextLayoutResult>()

    /** Neighbourhood names are drawn on every pan frame; measure each one once. */
    fun placeLayout(text: String): TextLayoutResult =
        placeLayouts.getOrPut(text) { textMeasurer.measure(text, placeStyle) }

    private val bounds = placements.mapValues { (_, at) -> plateBounds(at) }

    /** All layers use the same size limit so the name, its background and its collision box stay together. */
    fun ratio(id: Int, scale: Float): Float {
        val factor = stationLabelScale(id in metroNames, id in geometry.brtStations, !geometry.isSchematic)
        return (maxHeightPx / (WORLD_NAME_HEIGHT * factor * scale)).coerceAtMost(1f)
    }

    /** Shrink the rotated bounds around the station when the map exceeds the text zoom limit. */
    fun worldBox(id: Int, scale: Float): Rect? {
        val box = bounds[id] ?: return null
        val ratio = ratio(id, scale)
        if (ratio == 1f) return box
        val p = geometry.points.getValue(id)
        return Rect(p + (box.topLeft - p) * ratio, p + (box.bottomRight - p) * ratio)
    }

    /** Bounds of the full rotated plate for discovery and clock collision checks. */
    private fun plateBounds(at: LabelPlacement): Rect {
        val w = at.plate.width
        val h = at.plate.height
        val a = Math.toRadians(at.rotationDeg.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        // The four corners of the turned name (turned about its origin, as drawStations does).
        val xs = floatArrayOf(0f, w * c, w * c - h * s, -h * s)
        val ys = floatArrayOf(0f, w * s, w * s + h * c, h * c)
        val x = at.origin.x + at.plate.left * c - at.plate.top * s
        val y = at.origin.y + at.plate.left * s + at.plate.top * c
        return Rect(x + xs.min(), y + ys.min(), x + xs.max(), y + ys.max())
    }
}

/**
 * Measures the names and places them without overlap (about 400 of them: off the main thread, so the
 * names appear a beat later). With [emphasiseMetro] (metro and BRT shown together) the metro's names
 * are larger to distinguish them from bus stops.
 */
@Composable
internal fun rememberMapLabels(
    network: MetroNetwork,
    geometry: MapGeometry,
    emphasiseMetro: Boolean
): MapLabels {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val textMeasurer = rememberTextMeasurer(cacheSize = 512)
    // Tint at draw time so a theme change does not lay out every station again.
    val labelStyle =
        TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = Vazirmatn)
    // Station names are part of the map: measured once, sized in world units and
    // scaled with the zoom, so a placement that is free of overlaps stays free.
    val language = AppLocale.current
    val names: Map<Int, TextLayoutResult> = remember(network, labelStyle, textMeasurer, language, density) {
        val wrapAt = with(density) { (12.sp.toPx() * 7).toInt() }
        network.stations.associate {
            it.id to textMeasurer.measure(
                it.shown(),
                labelStyle,
                constraints = Constraints(maxWidth = wrapAt)
            )
        }
    }
    val worldPerTextPx = remember(labelStyle, textMeasurer, language, density) {
        WORLD_NAME_HEIGHT / textMeasurer.measure(
            if (language == ir.metromax.model.AppLanguage.ENGLISH) "A" else "ا",
            labelStyle
        ).size.height
    }
    // Placing ~400 names without overlap takes a moment: off the main thread (the names appear a beat later).
    val metroNames = remember(geometry, names, emphasiseMetro) {
        if (emphasiseMetro) names.filterKeys { it !in geometry.brtStations } else emptyMap()
    }
    // The same names in bold at the map's own size: drawn in the overlap-free placements.
    val boldWorldLabels: Map<Int, TextLayoutResult> = remember(network, labelStyle, textMeasurer, language, density) {
        val wrapAt = with(density) { (12.sp.toPx() * 7).toInt() }
        val bold = labelStyle.copy(fontWeight = FontWeight.Bold)
        network.stations.associate {
            it.id to textMeasurer.measure(
                it.shown(),
                bold,
                constraints = Constraints(maxWidth = wrapAt)
            )
        }
    }

    val placements by key(geometry, labelStyle, textMeasurer, emphasiseMetro, language) {
        produceState(emptyMap<Int, LabelPlacement>()) {
            value = withContext(Dispatchers.Default) {
                val sizes = names.mapValues { (id, layout) ->
                    val factor = stationLabelScale(
                        id in metroNames,
                        id in geometry.brtStations,
                        !geometry.isSchematic
                    )
                    // Reserve both weights so selection never moves the plate or clips a wrapped name.
                    val bold = boldWorldLabels.getValue(id)
                    val line = WORLD_NAME_HEIGHT * factor
                    val k = worldPerTextPx * factor
                    Size(
                        maxOf(layout.size.width, bold.size.width) * k + line * 0.36f,
                        maxOf(layout.size.height, bold.size.height) * k + line * 0.08f
                    )
                }
                val order = geometry.points.keys.sortedWith(
                    compareBy(
                        { it !in geometry.interchanges },
                        { it })
                )
                LabelPlacer(
                    points = geometry.points,
                    segments = geometry.tracks.flatMap { it.points.zipWithNext() },
                    gap = { if (it in geometry.interchanges) TRANSFER_NAME_GAP else NAME_GAP },
                    dotRadius = DOT_OBSTACLE,
                ).place(sizes, order)
            }
        }
    }
    val boldLabels: Map<Int, TextLayoutResult> = remember(network, labelStyle, textMeasurer, language, density) {
        val bold = labelStyle.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp)
        network.stations.associate { it.id to textMeasurer.measure(it.shown(), bold) }
    }
    val placeStyle = remember(colors.onSurface) {
        TextStyle(
            fontSize = 11.sp,
            color = colors.onSurface.copy(alpha = 0.5f),
            fontFamily = Vazirmatn
        )
    }
    return remember(textMeasurer, names, metroNames, placements, placeStyle, geometry, density) {
        MapLabels(
            textMeasurer,
            names,
            boldLabels,
            boldWorldLabels,
            metroNames,
            worldPerTextPx,
            placements,
            placeStyle,
            geometry,
            with(density) { MaxNameHeight.toPx() }
        )
    }
}

/**
 * The roads under the metro, drawn into a picture whenever the view has settled (80 ms without pan or
 * zoom); in between, the last picture is moved and scaled: smooth at any zoom.
 */
@Composable
internal fun rememberBaseImage(
    baseMap: BaseMap?,
    geographic: Boolean,
    size: () -> Size,
    scale: () -> Float,
    offsetNow: () -> Offset,
): State<BaseMap.RenderedBase?> {
    val density = LocalDensity.current
    val night = LocalBoard.current.dark
    val sizeNow = size()
    val image = remember(baseMap, sizeNow, density, night, geographic) {
        mutableStateOf<Pair<BaseMap, BaseMap.RenderedBase>?>(null)
    }
    val pictures = remember { StreetPictures() }
    val lastBase = remember { arrayOfNulls<BaseMap>(1) }
    DisposableEffect(pictures) {
        onDispose {
            pictures.releaseAll()
            lastBase[0]?.releasePictures()
        }
    }
    LaunchedEffect(baseMap, geographic, sizeNow, night, density) {
        val base = baseMap
        if (base != null) lastBase[0] = base
        // Pictures no longer shown are freed two steps late: the newest may still be on its way to the screen.
        if (!geographic || base == null || sizeNow.width <= 0f) {
            val token = pictures.markUnused()
            image.value = null
            try {
                delay(RELEASE_AFTER_MS)
            } finally {
                // A cancelled delay must still free the bitmaps, unless a newer picture was shown.
                pictures.releaseIf(token)
                if (pictures.shown == null) lastBase[0]?.releasePictures()
            }
            return@LaunchedEffect
        }
        val widths =
            with(density) { listOf(2.6.dp.toPx(), 1.7.dp.toPx(), 1.1.dp.toPx(), 0.75.dp.toPx()) }
        val inks = (if (night) NightRoads else DayRoads).map { it.toArgb() }
        @OptIn(FlowPreview::class)
        snapshotFlow { scale() to offsetNow() }
            .debounce(80)
            .collectLatest { (sc, o) ->
                if (sc <= 0f) return@collectLatest
                val cached = image.value?.second
                if (cached != null && sc == cached.scale && coversPan(
                        cached.origin,
                        o,
                        cached.margin
                    )
                ) return@collectLatest
                val origin = if (cached != null && sc == cached.scale) {
                    sharedAnchor(cached.origin, o, cached.margin * ROAD_REUSE)
                } else o
                val fresh = base.render(sc, origin, sizeNow, widths, inks, pictures.shown)
                try {
                    pictures.show(fresh)
                    image.value = base to fresh
                } catch (error: Throwable) {
                    if (pictures.shown !== fresh && pictures.retired !== fresh) fresh.release()
                    throw error
                }
            }
    }
    // A newly selected city's layer can be cached before its first picture is rendered.
    return remember(image) {
        derivedStateOf { image.value?.takeIf { it.first === baseMap }?.second }
    }
}

/** A street picture taken off the screen is freed this much later (a frame may still be drawing it). */
private const val RELEASE_AFTER_MS = 500L
