package ir.metromax.ui.map

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.FlowPreview
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.filled.Map
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ir.metromax.ui.theme.Vazirmatn
import ir.metromax.model.MetroNetwork
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.geometry.Rect
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.runtime.State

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
) {
    /**
     * The box a station's name covers on the map (world units, the turned name's outer box), as drawn: the metro's
     * bigger names, the BRT's smaller ones, the city map's smaller still. Null without a placed name.
     */
    fun worldBox(id: Int, brt: Boolean, geographic: Boolean): Rect? {
        val at = placements[id] ?: return null
        val layout = metroNames[id] ?: names[id] ?: return null
        val k = (if (metroNames[id] != null) METRO_NAME_BOOST else if (brt) BRT_NAME_SIZE else 1f) * (if (geographic) GEO_NAME_SIZE else 1f)
        val w = layout.size.width * worldPerTextPx * k
        val h = layout.size.height * worldPerTextPx * k
        val a = Math.toRadians(at.rotationDeg.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        // The four corners of the turned name (turned about its origin, as drawStations does).
        val xs = floatArrayOf(0f, w * c, w * c - h * s, -h * s)
        val ys = floatArrayOf(0f, w * s, w * s + h * c, h * c)
        return Rect(at.origin.x + xs.min(), at.origin.y + ys.min(), at.origin.x + xs.max(), at.origin.y + ys.max())
    }
}

/**
 * Measures the names and places them without overlap (about 400 of them: off the main thread, so the
 * names appear a beat later). With [emphasiseMetro] (metro and BRT shown together) the metro's names
 * are bigger and take their line's colour.
 */
@Composable
internal fun rememberMapLabels(network: MetroNetwork, geometry: MapGeometry, emphasiseMetro: Boolean): MapLabels {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val textMeasurer = rememberTextMeasurer(cacheSize = 256)
    val labelStyle = TextStyle(fontSize = 12.sp, color = colors.onSurface, fontFamily = Vazirmatn)
    // Station names are part of the map: measured once, sized in world units and
    // scaled with the zoom, so a placement that is free of overlaps stays free.
    val names: Map<Int, TextLayoutResult> = remember(network, labelStyle) {
        val wrapAt = with(density) { (12.sp.toPx() * 7).toInt() }
        network.stations.associate {
            it.id to textMeasurer.measure(it.nameFa, labelStyle, constraints = Constraints(maxWidth = wrapAt))
        }
    }
    val worldPerTextPx = remember(labelStyle) { WORLD_NAME_HEIGHT / textMeasurer.measure("ا", labelStyle).size.height }
    // Placing ~400 names without overlap takes a moment: off the main thread (the names appear a beat later).
    val placements: Map<Int, LabelPlacement> by produceState(emptyMap(), geometry, names) {
        val sizes = names.mapValues { (_, l) -> Size(l.size.width * worldPerTextPx, l.size.height * worldPerTextPx) }
        value = withContext(Dispatchers.Default) {
            val order = geometry.points.keys.sortedWith(compareBy({ it !in geometry.interchanges }, { it }))
            LabelPlacer(
                points = geometry.points,
                segments = geometry.segments.flatMap { geometry.polyline(it).zipWithNext() },
                gap = NAME_GAP, dotRadius = DOT_OBSTACLE,
            ).place(sizes, order)
        }
    }
    val boldLabels: Map<Int, TextLayoutResult> = remember(network, labelStyle) {
        val bold = labelStyle.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp)
        network.stations.associate { it.id to textMeasurer.measure(it.nameFa, bold) }
    }
    // The same names in bold at the map's own size: drawn in the overlap-free placements.
    val boldWorldLabels: Map<Int, TextLayoutResult> = remember(network, labelStyle) {
        val wrapAt = with(density) { (12.sp.toPx() * 7).toInt() }
        val bold = labelStyle.copy(fontWeight = FontWeight.Bold)
        network.stations.associate { it.id to textMeasurer.measure(it.nameFa, bold, constraints = Constraints(maxWidth = wrapAt)) }
    }

    // Metro and BRT names together: the metro's get bigger and take their line's colour, to stand apart from the bus stops'.
    val metroNames: Map<Int, TextLayoutResult> = remember(network, labelStyle, emphasiseMetro) {
        if (!emphasiseMetro) emptyMap() else {
            val wrapAt = with(density) { (12.sp.toPx() * 7).toInt() }
            network.stations.filter { !network.isBrtStation(it.id) }.associate { st ->
                val color = network.linesOf(st.id).firstOrNull()?.let { Color(it.color.toInt()) } ?: colors.onSurface
                st.id to textMeasurer.measure(st.nameFa, labelStyle.copy(color = color, fontWeight = FontWeight.Bold),
                    constraints = Constraints(maxWidth = wrapAt))
            }
        }
    }
    val placeStyle = remember(colors.onSurface) { TextStyle(fontSize = 11.sp, color = colors.onSurface.copy(alpha = 0.5f), fontFamily = Vazirmatn) }
    return MapLabels(textMeasurer, names, boldLabels, boldWorldLabels, metroNames, worldPerTextPx, placements, placeStyle)
}

/**
 * The roads under the metro, drawn into a picture whenever the view has settled (80 ms without pan or
 * zoom); in between, the last picture is moved and scaled: smooth at any zoom.
 */
@Composable
internal fun rememberBaseImage(
    baseMap: BaseMap?, geographic: Boolean, size: () -> Size, scale: () -> Float, offsetNow: () -> Offset,
): State<BaseMap.RenderedBase?> {
    val density = LocalDensity.current
    val roadInk = MaterialTheme.colorScheme.onSurface
    val image = remember { mutableStateOf<Pair<BaseMap, BaseMap.RenderedBase>?>(null) }
    val sizeNow = size()
    LaunchedEffect(baseMap, geographic, sizeNow, roadInk) {
        val base = baseMap
        // Pictures no longer shown are freed two steps late: the newest may still be on its way to the screen.
        var retired: BaseMap.RenderedBase? = null
        if (!geographic || base == null || sizeNow.width <= 0f) {
            val last = image.value?.second
            image.value = null
            delay(RELEASE_AFTER_MS)
            last?.release()
            return@LaunchedEffect
        }
        val widths = with(density) { listOf(1.8.dp.toPx(), 1.3.dp.toPx(), 0.9.dp.toPx(), 0.7.dp.toPx()) }
        val inks = listOf(0.20f, 0.15f, 0.11f, 0.08f).map { roadInk.copy(alpha = it).toArgb() }
        @OptIn(FlowPreview::class)
        snapshotFlow { scale() to offsetNow() }
            .debounce(80)
            .collectLatest { (sc, o) ->
                if (sc <= 0f) return@collectLatest
                val fresh = base.render(sc, o, sizeNow, widths, inks)
                val previous = image.value?.second
                image.value = base to fresh
                retired?.release()
                retired = previous
            }
    }
    // A newly selected city's layer can be cached before its first picture is rendered.
    return remember(baseMap) {
        derivedStateOf { image.value?.takeIf { it.first === baseMap }?.second }
    }
}

/** A street picture taken off the screen is freed this much later (a frame may still be drawing it). */
private const val RELEASE_AFTER_MS = 500L
