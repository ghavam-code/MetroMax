package ir.metroyab.ui.map

import androidx.compose.ui.graphics.FilterQuality
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.FlowPreview
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.filled.Map
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Text
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import ir.metroyab.R
import ir.metroyab.ui.components.rememberNow
import ir.metroyab.ui.components.rememberPulse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ir.metroyab.ui.theme.Vazirmatn
import ir.metroyab.engine.Estimate
import ir.metroyab.schedule.TrainMatch
import ir.metroyab.schedule.TehranClock
import ir.metroyab.schedule.Timetable
import ir.metroyab.schedule.TrainPosition
import ir.metroyab.model.MetroNetwork
import kotlinx.coroutines.delay

/**
 * Offline metro map: lines at their real geographic positions, pinch-zoom, pan,
 * tap on a station, and a pulsing "you are here" marker that glides between stations.
 */
@Composable
fun MetroMap(
    network: MetroNetwork,
    geometry: MapGeometry,
    estimate: Estimate,
    /** The user is on a train (not waiting on a platform or walking to a transfer). */
    riding: Boolean,
    destinationId: Int?,
    pathStations: Set<Int>,
    selectedStationId: Int?,
    onStationTap: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    /** Official timetable: lets the map show every scheduled train (toggle). */
    timetable: Timetable? = null,
    /** The scheduled train the user rides (with its delay), drawn highlighted. */
    ownTrain: TrainMatch? = null,
    /** Stations the train ran through without stopping on this ride. */
    passedStations: Set<Int> = emptySet(),
    /** Live movement of all trains is a Pro feature; [onTrainsLocked] explains it otherwise. */
    liveTrainsAllowed: Boolean = true,
    onTrainsLocked: () -> Unit = {},
    /** BRT layer shown (null: the data has no BRT, no button). */
    brtShown: Boolean? = null,
    onToggleBrt: () -> Unit = {},
    /** Metro layer shown (null: no button). The layers are M, B and the city map; each is its own switch. */
    metroShown: Boolean? = null,
    onToggleMetro: () -> Unit = {},
    /** Where the GPS says the user is (the world), pulsing apart from "you are here": the position itself on
     *  the city map, the BRT stop it is at on the schematic one. */
    gpsPoint: Offset? = null,
    /** The roads under the metro (geographic map only). */
    baseMap: BaseMap? = null,
    /** True = the city map, false = the schematic one; null: no choice offered. */
    geographicStyle: Boolean? = null,
    onToggleStyle: () -> Unit = {},
    /** A tap on empty map (not on a station): the world point, for choosing a place on the map. */
    onWorldTap: ((Offset) -> Unit)? = null,
    /** Draw no lines, stations or names: the city map alone (no metro, no BRT switched on). */
    hideNetwork: Boolean = false,
    /** Live trains on/off: kept by the caller, so it can tie them to the metro switch. */
    trainsOn: Boolean = false,
    onTrainsToggle: () -> Unit = {},
) {
    val geographic = !geometry.isSchematic
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    var size by remember { mutableStateOf(Size.Zero) }
    var scale by remember { mutableFloatStateOf(0f) }        // pixels per metre; 0 = not fitted yet
    var offset by remember { mutableStateOf(Offset.Zero) }   // screen position of world origin
    var follow by remember { mutableStateOf(true) }
    var showNames by rememberSaveable { mutableStateOf(true) }
    val borders by rememberBorders()
    val showTrains = trainsOn && liveTrainsAllowed
    // Scheduled positions of all trains, refreshed every few seconds while shown and visible,
    // computed off the main thread (a few thousand trips).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val trains by produceState(emptyList<TrainPosition>(), showTrains, timetable, lifecycle) {
        if (showTrains && timetable != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                value = withContext(Dispatchers.Default) { timetable.positions(TehranClock.dayType(now), TehranClock.secondOfDay(now)) }
                delay(3_000)
            }
        }
        value = emptyList()
    }

    // The marker moves with time only on a train (or with our train known): only then a clock,
    // once a second and only while visible. Otherwise nothing on the map changes by itself.
    val clocked = riding || ownTrain != null
    val now = if (clocked) rememberNow(1_000).value else 0L
    // Our train where its timetable plus the measured delay puts it.
    val ownPosition = ownTrain?.let { m ->
        timetable?.positionOf(m.train, TehranClock.secondOfDay(now) - m.delayS)
            ?.let { geometry.pointBetween(m.train.lineId, it.fromStation, it.toStation, it.fraction) }
    }
    val runMillis = ownTrain?.train?.let { t ->
        val a = estimate.stationId?.let(t::timeAt)
        val b = estimate.nextStationId?.let(t::timeAt)
        if (a != null && b != null && b > a) (b - a) * 1000L else null
    } ?: MapGeometry.DEFAULT_HOP_MS
    val markerPoint = geometry.markerPosition(estimate, now, riding, runMillis)
    val markerTarget = markerPoint?.position
    val hasMarker = markerTarget != null
    // What the view follows: the metro marker, else (outside the metro) the GPS position.
    val followTarget = markerTarget ?: gpsPoint
    val hasFollow = followTarget != null
    // Glide between positions, but jump straight to the first fix and across long gaps (the GPS
    // to the metro marker when entering a station): no sweep across the city.
    val markerAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var markerShown by remember { mutableStateOf(false) }
    LaunchedEffect(followTarget) {
        when {
            followTarget == null -> markerShown = false
            !markerShown || (markerAnim.value - followTarget).getDistance() > 3_000f -> { markerAnim.snapTo(followTarget); markerShown = true }
            else -> markerAnim.animateTo(followTarget, tween(900, easing = LinearEasing))
        }
    }
    // markerAnim.value is read only while drawing: a gliding marker redraws, it never recomposes.

    val fitScale = remember(size, geometry) { fitScale(geometry.bounds, size) }
    val coreScale = remember(size, geometry) { fitScale(geometry.coreBounds, size) }
    if (scale == 0f && coreScale > 0f) {
        // Start where the names can be read (they are on by default), centred on the core; the city
        // map opens nearer: the centre of Tehran, not Karaj to Parand.
        val readable = with(density) { COMFORT_NAME_HEIGHT.toPx() } / WORLD_NAME_HEIGHT
        scale = if (geographic) maxOf(coreScale * 1.5f, GEO_START_SCALE)
        else if (showNames) maxOf(coreScale, readable) else coreScale
        offset = Offset(size.width / 2, size.height / 2) - geometry.coreBounds.center * scale
    }
    // In follow mode the marker is kept in the centre; otherwise the user's pan applies.
    // A function, called while drawing and in gestures, so it reads the latest values.
    val markerVisible by rememberUpdatedState(hasFollow)
    val offsetNow: () -> Offset = {
        if (follow && markerVisible && scale > 0f) Offset(size.width / 2, size.height / 2) - markerAnim.value * scale else offset
    }

    val minScale = fitScale * 0.5f
    // The city map zooms down to the streets (a few metres a pixel).
    val maxScale = if (geographic) GEO_MAX_SCALE else fitScale * 90f
    val followScale = if (geographic) GEO_FOLLOW_SCALE else fitScale * FOLLOW_ZOOM
    // Gesture handlers are installed once; read the latest values through these.
    val currentScale by rememberUpdatedState(scale)
    val currentMin by rememberUpdatedState(minScale)
    val currentMax by rememberUpdatedState(maxScale)

    // Switching between the maps: refit the new one and keep the user's position on screen.
    var shownStyle by remember { mutableStateOf(geographic) }
    LaunchedEffect(geographic) {
        if (shownStyle != geographic) { shownStyle = geographic; scale = 0f; follow = true }
    }

    // First fix of the position: zoom in on it.
    LaunchedEffect(hasFollow, fitScale) {
        if (hasFollow && follow && fitScale > 0f) scale = scale.coerceAtLeast(followScale)
    }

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
    val emphasiseMetro = brtShown == true && showNames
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
    // The roads under the metro, drawn into a picture whenever the view has settled (80 ms without
    // pan or zoom); in between, the last picture is moved and scaled: smooth at any zoom.
    var baseImage by remember { mutableStateOf<BaseMap.RenderedBase?>(null) }
    val roadInk = colors.onSurface
    LaunchedEffect(baseMap, geographic, size, roadInk) {
        val base = baseMap
        if (!geographic || base == null || size.width <= 0f) { baseImage = null; return@LaunchedEffect }
        val widths = with(density) { listOf(1.8.dp.toPx(), 1.3.dp.toPx(), 0.9.dp.toPx(), 0.7.dp.toPx()) }
        val inks = listOf(0.20f, 0.15f, 0.11f, 0.08f).map { roadInk.copy(alpha = it).toArgb() }
        @OptIn(FlowPreview::class)
        snapshotFlow { scale to offsetNow() }
            .debounce(80)
            .collectLatest { (sc, o) -> if (sc > 0f) baseImage = base.render(sc, o, size, widths, inks) }
    }
    // Pulse only while the map is on screen (the live screen scrolls it out of view).
    var onScreen by remember { mutableStateOf(true) }
    Box(modifier.onGloballyPositioned { c -> onScreen = c.boundsInWindow().let { it.width > 0f && it.height > 0f } }) {
        // Layer 1, the map itself: redrawn on pan, zoom or new data - not every frame.
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer()
                .onSizeChanged { size = Size(it.width.toFloat(), it.height.toFloat()) }
                .pointerInput(geometry) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val old = currentScale
                        if (old <= 0f) return@detectTransformGestures
                        val newScale = (old * zoom).coerceIn(currentMin, currentMax)
                        // Zoom around the fingers, then apply the pan.
                        offset = centroid - (centroid - offsetNow()) * (newScale / old) + pan
                        scale = newScale
                        if (pan != Offset.Zero || zoom != 1f) follow = false
                    }
                }
                .pointerInput(geometry) {
                    detectTapGestures(onDoubleTap = { tap ->
                        // Double tap: zoom in twice as far around the finger.
                        val old = currentScale
                        if (old > 0f) {
                            val newScale = (old * 2f).coerceIn(currentMin, currentMax)
                            offset = tap - (tap - offsetNow()) * (newScale / old)
                            scale = newScale
                            follow = false
                        }
                    }) { tap ->
                        val radius = with(density) { 28.dp.toPx() }
                        val hit = geometry.points.minByOrNull { (_, p) ->
                            (p * currentScale + offsetNow() - tap).getDistance()
                        }?.takeIf { (_, p) -> (p * currentScale + offsetNow() - tap).getDistance() <= radius }
                        if (hit == null) onWorldTap?.invoke((tap - offsetNow()) / currentScale)
                        onStationTap(hit?.key)
                    }
                },
        ) {
            if (scale <= 0f) return@Canvas
            val o0 = offsetNow()
            val toScreen = { p: Offset -> p * scale + o0 }
            val dimOthers = pathStations.isNotEmpty()
            // Shrink dots and tracks when zoomed out so the centre does not turn into a blob.
            val detail = (scale * DETAIL_DISTANCE_M / 40.dp.toPx()).coerceIn(0.35f, 1f)
            val lineWidth = 5.dp.toPx() * detail.coerceAtLeast(0.6f)
            val brtDash = PathEffect.dashPathEffect(floatArrayOf(lineWidth * 2.2f, lineWidth * 1.4f))

            // Borders of the provinces and their cities: always drawn on the real map, under everything.
            if (geographic) borders?.items?.let { all ->
                val dash = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx() / scale, 6.dp.toPx() / scale))
                withTransform({
                    translate(o0.x, o0.y)
                    scale(scale, scale, pivot = Offset.Zero)
                }) {
                    for (b in all) {
                        if (b.province) drawPath(b.path, colors.tertiary.copy(alpha = 0.85f),
                            style = Stroke(width = 2.2.dp.toPx() / scale, pathEffect = dash))
                    }
                    // The cities' borders too, fainter and thinner.
                    for (b in all) {
                        if (!b.province) drawPath(b.path, colors.onSurface.copy(alpha = 0.35f), style = Stroke(width = 1.dp.toPx() / scale))
                    }
                }
            }

            // 0) the city under the metro: roads (fainter the smaller), then the districts' names
            if (geographic && baseMap != null) {
                // The roads: a picture drawn off the main thread, moved and scaled to the view (see BaseMap.render).
                baseImage?.let { b ->
                    val k = scale / b.scale
                    withTransform({
                        translate((-b.margin - b.origin.x) * k + o0.x, (-b.margin - b.origin.y) * k + o0.y)
                        scale(k / b.quality, k / b.quality, pivot = Offset.Zero)
                    }) { drawImage(b.image, filterQuality = FilterQuality.Low) }
                }
                val taken = mutableListOf<Rect>()
                var drawn = 0
                for (place in baseMap.places) {
                    if (scale < PLACE_MIN_SCALE[place.kind.coerceIn(0, 4)] || drawn >= 40) continue
                    val c = toScreen(Offset(place.x, place.y))
                    if (c.x < 0 || c.y < 0 || c.x > size.width || c.y > size.height) continue
                    val layout = textMeasurer.measure(place.name, placeStyle)
                    val box = Rect(c.x - layout.size.width / 2f, c.y - layout.size.height / 2f,
                        c.x + layout.size.width / 2f, c.y + layout.size.height / 2f).inflate(4f)
                    if (taken.any { it.overlaps(box) }) continue
                    taken += box
                    drawn++
                    drawText(layout, topLeft = Offset(box.left + 4f, box.top + 4f))
                }
            }

            if (!hideNetwork) {
            // 1) tracks
            for (s in geometry.segments) {
                val onPath = s.from in pathStations && s.to in pathStations
                val color = Color(s.color.toInt()).copy(alpha = if (dimOthers && !onPath) 0.25f else 1f)
                val width = (if (onPath) lineWidth * 1.6f else lineWidth) * if (s.brt) BRT_WIDTH else 1f
                val dash = if (s.brt) brtDash else null
                for ((a, b) in geometry.polyline(s).zipWithNext()) {
                    drawLine(color, toScreen(a), toScreen(b), strokeWidth = width, cap = StrokeCap.Round, pathEffect = dash)
                }
            }

            // 2) station names (world-scaled), then dots
            val important = setOfNotNull(estimate.stationId, estimate.nextStationId, destinationId, selectedStationId)
            // City map: names smaller and only when zoomed in further (metro and BRT together crowd it);
            // the BRT's later than the metro's.
            val minNamePx = MIN_NAME_HEIGHT.toPx() * (if (geographic) GEO_NAME_ZOOM else 1f)
            val namesReadable = WORLD_NAME_HEIGHT * scale >= minNamePx
            val brtNamesReadable = WORLD_NAME_HEIGHT * scale >= minNamePx * BRT_NAME_ZOOM
            val placedNames = showNames && namesReadable
            if (placedNames) {
                val textScale = scale * worldPerTextPx
                for ((id, placement) in placements) {
                    val isBrt = id in geometry.brtStations
                    if (isBrt && !brtNamesReadable && id !in important) continue
                    val emphasised = id in important
                    val big = metroNames[id]
                    val layout = (if (emphasised) boldWorldLabels[id] else big ?: names[id]) ?: continue
                    val o = toScreen(placement.origin)
                    if (o.x < -size.width || o.y < -size.height || o.x > 2 * size.width || o.y > 2 * size.height) continue
                    val k = when {
                        emphasised -> 1f
                        big != null -> METRO_NAME_BOOST
                        isBrt -> BRT_NAME_SIZE
                        else -> 1f
                    } * (if (geographic) GEO_NAME_SIZE else 1f)
                    withTransform({
                        translate(o.x, o.y)
                        rotate(placement.rotationDeg, pivot = Offset.Zero)
                        scale(textScale * k, textScale * k, pivot = Offset.Zero)
                    }) {
                        // Important names keep their own overlap-free spot; a pill makes them stand out.
                        if (emphasised) {
                            val pad = layout.size.height * 0.15f
                            drawRoundRect(colors.surface.copy(alpha = 0.85f), Offset(-pad, -pad / 2),
                                Size(layout.size.width + 2 * pad, layout.size.height + pad), CornerRadius(pad * 2))
                        }
                        drawText(layout)
                    }
                }
            }
            // Fixed-size names (zoomed out): each takes the first side of its dot that is free.
            val takenLabels = mutableListOf<Rect>()
            for ((id, p) in geometry.points) {
                val c = toScreen(p)
                if (c.x < -50 || c.y < -50 || c.x > size.width + 50 || c.y > size.height + 50) continue
                val interchange = id in geometry.interchanges
                val r = (if (interchange) 6.dp else 4.dp).toPx() * detail
                if (id in geometry.brtStations) {
                    // The bus-stop sign: a small square, smaller than a metro station.
                    val h = r * 0.8f
                    drawRect(Color.White, c - Offset(h, h), Size(2 * h, 2 * h))
                    drawRect(Color(0xFF263238), c - Offset(h, h), Size(2 * h, 2 * h), style = Stroke(1.2.dp.toPx() * detail))
                    if (id == destinationId) drawCircle(Color(0xFF2E7D32), r + 5.dp.toPx(), c, style = Stroke(3.dp.toPx()))
                    if (id == selectedStationId) drawCircle(colors.primary, r + 4.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                    if (id in important && !placedNames) boldLabels[id]?.let { drawLabel(it, c, r, colors.surface, takenLabels) }
                    continue
                }
                drawCircle(Color.White, r, c)
                if (id in passedStations) {
                    // Run through on this ride: grey dot, struck through.
                    drawCircle(Color(0xFF9E9E9E), r, c)
                    val k = r * 1.6f
                    drawLine(Color(0xFF616161), c + Offset(-k, k), c + Offset(k, -k), strokeWidth = 2.dp.toPx() * detail)
                } else if (id in geometry.passOnly) {
                    drawCircle(UNDER_CONSTRUCTION, r, c, style = Stroke(2.5.dp.toPx() * detail))
                } else {
                    drawCircle(Color(0xFF263238), r, c, style = Stroke((if (interchange) 2.dp else 1.5.dp).toPx() * detail))
                }
                if (id == destinationId) drawCircle(Color(0xFF2E7D32), r + 5.dp.toPx(), c, style = Stroke(3.dp.toPx()))
                if (id == selectedStationId) drawCircle(colors.primary, r + 4.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                if (id in important && !placedNames) {
                    val layout = boldLabels[id] ?: continue
                    // Keep the current station's name clear of the "you are here" marker.
                    val gap = if (hasMarker && id == estimate.stationId) 14.dp.toPx() else r
                    drawLabel(layout, c, gap, colors.surface, takenLabels)
                }
            }

            }
            // 2b) scheduled trains: arrows pointing where they are heading
            fun lineColor(lineId: String) = network.lineById[lineId]?.color?.let { Color(it.toInt()) } ?: Color.Gray
            for (pos in trains) {
                val own = ownTrain != null && pos.train.pattern.id == ownTrain.train.pattern.id && pos.train.index == ownTrain.train.index
                if (own) continue   // drawn below at its delay-corrected position
                val point = geometry.pointBetween(pos.train.lineId, pos.fromStation, pos.toStation, pos.fraction) ?: continue
                val c = toScreen(point.position)
                if (c.x < -20 || c.y < -20 || c.x > size.width + 20 || c.y > size.height + 20) continue
                drawTrain(c, point.direction, 7.dp.toPx(), lineColor(pos.train.lineId), own = false)
            }

        }

        // Layer 2: our train and "you are here". Only this small layer animates every frame.
        if (scale > 0f && (hasMarker || ownPosition != null || gpsPoint != null)) {
            // Pulsing while it means something - on the move or just arrived; still otherwise.
            val pulsing = riding || (estimate.arrivedAtMillis > 0 && System.currentTimeMillis() - estimate.arrivedAtMillis < PULSE_AFTER_ARRIVAL_MS)
            MarkerLayer(
                scale = scale, offsetNow = offsetNow, marker = { markerAnim.value }, hasMarker = hasMarker, pulsing = pulsing && onScreen,
                heading = markerPoint?.direction ?: Offset.Zero, ownPosition = ownPosition,
                ownColor = ownTrain?.let { network.lineById[it.train.lineId]?.color?.let { c -> Color(c.toInt()) } },
                dot = colors.primary, gpsPoint = gpsPoint,
            )
        }

        // The buttons fold into one after 30 s without a touch on them; the one button opens them again.
        var buttonsOpen by rememberSaveable { mutableStateOf(true) }
        var buttonsTouched by remember { mutableIntStateOf(0) }
        LaunchedEffect(buttonsOpen, buttonsTouched) {
            if (buttonsOpen) { delay(BUTTONS_FOLD_MS); buttonsOpen = false }
        }
        if (!buttonsOpen) {
            SmallFloatingActionButton(
                onClick = { buttonsOpen = true },
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            ) { Icon(Icons.Default.Tune, null) }
        } else Column(
            Modifier.align(Alignment.BottomStart).padding(10.dp).pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) { awaitPointerEvent(PointerEventPass.Initial); buttonsTouched++ }
                }
            },
        ) {
            SmallFloatingActionButton(onClick = { zoomBy(1.6f, size, minScale, maxScale, scale, offsetNow()) { s, o -> scale = s; offset = o } }) {
                Icon(Icons.Default.Add, null)
            }
            SmallFloatingActionButton(onClick = { zoomBy(1 / 1.6f, size, minScale, maxScale, scale, offsetNow()) { s, o -> scale = s; offset = o } }) {
                Icon(Icons.Default.Remove, null)
            }
            SmallFloatingActionButton(onClick = {
                follow = false
                scale = fitScale
                offset = Offset(size.width / 2, size.height / 2) - geometry.bounds.center * fitScale
            }) { Icon(Icons.Default.ZoomOutMap, null) }
            SmallFloatingActionButton(
                onClick = {
                    showNames = !showNames
                    // Turning names on while zoomed far out: zoom in until they can be read.
                    val wanted = with(density) { COMFORT_NAME_HEIGHT.toPx() } / WORLD_NAME_HEIGHT
                    if (showNames && scale < wanted) {
                        zoomBy(wanted / scale, size, minScale, maxScale, scale, offsetNow()) { s, o -> scale = s; offset = o }
                    }
                },
                containerColor = if (showNames) colors.primaryContainer else colors.surfaceVariant,
            ) { Icon(Icons.Default.TextFields, stringResource(R.string.map_toggle_names)) }
            if (metroShown != null) {
                SmallFloatingActionButton(
                    onClick = onToggleMetro,
                    containerColor = if (metroShown) colors.primaryContainer else colors.surfaceVariant,
                ) { Text("M", fontWeight = androidx.compose.ui.text.font.FontWeight.Black) }
            }
            if (brtShown != null) {
                SmallFloatingActionButton(
                    onClick = onToggleBrt,
                    containerColor = if (brtShown) colors.primaryContainer else colors.surfaceVariant,
                ) { Text("B", fontWeight = androidx.compose.ui.text.font.FontWeight.Black) }
            }
            if (timetable != null && !timetable.isEmpty) {
                SmallFloatingActionButton(
                    onClick = { if (liveTrainsAllowed) onTrainsToggle() else onTrainsLocked() },
                    containerColor = if (showTrains) colors.primaryContainer else colors.surfaceVariant,
                ) { Icon(Icons.Default.DirectionsSubway, stringResource(R.string.map_toggle_trains)) }
            }
            if (geographicStyle != null) {
                SmallFloatingActionButton(
                    onClick = onToggleStyle,
                    containerColor = if (geographicStyle) colors.primaryContainer else colors.surfaceVariant,
                ) { Icon(Icons.Default.Map, stringResource(R.string.map_toggle_style)) }
            }
            if (hasFollow) {
                SmallFloatingActionButton(
                    onClick = {
                        follow = true
                        scale = scale.coerceAtLeast(followScale)
                    },
                    containerColor = if (follow) colors.primaryContainer else colors.surfaceVariant,
                ) { Icon(Icons.Default.MyLocation, null) }
            }
            // Under all of them: fold the column away by hand.
            SmallFloatingActionButton(onClick = { buttonsOpen = false }) { Icon(Icons.Default.ExpandMore, null) }
        }
    }
}

/**
 * The pulsing "you are here" and our own train: the two marks may sit on top of each other
 * only when both agree (train about where the cells put us). The halo is drawn once into a
 * small layer of its own and the pulse only scales and fades that layer, so a pulse frame
 * redraws nothing - the GPU moves one small texture. The dot and the train redraw only when
 * they move.
 */
@Composable
private fun BoxScope.MarkerLayer(
    scale: Float, offsetNow: () -> Offset, marker: () -> Offset, hasMarker: Boolean, pulsing: Boolean, heading: Offset,
    ownPosition: TrackPoint?, ownColor: Color?, dot: Color, gpsPoint: Offset? = null,
) {
    // The GPS dot (a BRT stop): its own colour, and it pulses for as long as it is shown.
    val gpsPulse = rememberPulse(gpsPoint != null, periodMs = 1_200)
    if (gpsPoint != null) {
        val density = LocalDensity.current
        val (base, grow) = with(density) { MARKER_DOT.toPx() to HALO_GROW.toPx() }
        Box(
            Modifier.align(AbsoluteAlignment.TopLeft).size(with(density) { ((base + grow) * 2).toDp() })
                .graphicsLayer {
                    val c = gpsPoint * scale + offsetNow()
                    translationX = c.x - size.width / 2
                    translationY = c.y - size.height / 2
                    val p = gpsPulse.value
                    val s = (base + grow * p) / (base + grow)
                    scaleX = s
                    scaleY = s
                    alpha = 1 - p
                }
                .drawBehind { drawCircle(GPS_COLOR.copy(alpha = 0.5f)) },
        )
    }
    // Not pulsing: a still halo of the same size and look.
    val pulse = rememberPulse(hasMarker && pulsing, rest = HALO_REST)
    if (hasMarker) {
        val density = LocalDensity.current
        val (base, grow) = with(density) { MARKER_DOT.toPx() to HALO_GROW.toPx() }
        val halo = dot.copy(alpha = 0.45f)
        Box(
            Modifier.align(AbsoluteAlignment.TopLeft).size(with(density) { ((base + grow) * 2).toDp() })
                .graphicsLayer {
                    val c = marker() * scale + offsetNow()
                    translationX = c.x - size.width / 2
                    translationY = c.y - size.height / 2
                    val p = pulse.value
                    val s = (base + grow * p) / (base + grow)
                    scaleX = s
                    scaleY = s
                    alpha = 1 - p
                }
                .drawBehind { drawCircle(halo) },
        )
    }
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val o = offsetNow()
        val toScreen = { p: Offset -> p * scale + o }
        val m = marker()
        val together = hasMarker && ownPosition != null && (ownPosition.position - m).getDistance() <= OWN_TRAIN_SNAP
        if (ownPosition != null && ownColor != null && !together) {
            drawTrain(toScreen(ownPosition.position), ownPosition.direction, 10.dp.toPx(), ownColor, own = true)
        }
        gpsPoint?.let { g ->
            val gc = toScreen(g)
            drawCircle(Color.White, 8.dp.toPx(), gc)
            drawCircle(GPS_COLOR, 6.dp.toPx(), gc)
        }
        if (!hasMarker) return@Canvas
        val c = toScreen(m)
        val base = MARKER_DOT.toPx()
        if (together && ownColor != null) {
            drawTrain(c, heading.takeIf { it != Offset.Zero } ?: ownPosition.direction, 14.dp.toPx(), ownColor, own = true)
            drawCircle(Color.White, 5.dp.toPx(), c)
            drawCircle(dot, 4.dp.toPx(), c)
        } else {
            drawCircle(Color.White, base + 2.dp.toPx(), c)
            drawCircle(dot, base, c)
        }
    }
}

private val GPS_COLOR = Color(0xFFFF6D00)   // orange: the GPS, apart from "you are here"
private val MARKER_DOT = 9.dp
private val HALO_GROW = 22.dp
private const val HALO_REST = 0.35f
private const val DETAIL_DISTANCE_M = 1_000f  // full-size dots once one hop spans 40 dp
private val UNDER_CONSTRUCTION = Color(0xFF7B2D4E)  // dark ring, as on the official map
private const val WORLD_NAME_HEIGHT = 300f    // station-name line height in world units (0.3 hop)
private const val NAME_GAP = 230f             // station centre -> name, world units
private const val DOT_OBSTACLE = 130f         // station dot size the names keep clear of
private val MIN_NAME_HEIGHT = 7.dp            // below this the names are unreadable: hide them
private val COMFORT_NAME_HEIGHT = 12.dp       // zoom target when the user switches names on
private const val FOLLOW_ZOOM = 5f
/** City map scales, pixels per metre: the opening view, the zoom that follows the user, the deepest zoom. */
private const val BUTTONS_FOLD_MS = 30_000L
private const val GEO_START_SCALE = 0.045f
private const val GEO_FOLLOW_SCALE = 0.12f
private const val GEO_MAX_SCALE = 8f
private const val METRO_NAME_BOOST = 1.15f
/** City map: name size and the extra zoom they ask for; BRT names smaller still and later. */
private const val GEO_NAME_SIZE = 0.8f
private const val GEO_NAME_ZOOM = 1.6f
private const val BRT_NAME_SIZE = 0.85f
private const val BRT_NAME_ZOOM = 1.8f
/** Pixels per metre from which a place name shows: city, town, district, neighbourhood, quarter. */
private val PLACE_MIN_SCALE = floatArrayOf(0.002f, 0.006f, 0.02f, 0.05f, 0.05f)
private const val PULSE_AFTER_ARRIVAL_MS = 15_000L
private const val BRT_WIDTH = 0.55f           // BRT corridors: thinner than metro tracks
private const val OWN_TRAIN_SNAP = 600f       // world units (0.6 hop): train and user "agree"

private fun fitScale(bounds: Rect, size: Size): Float {
    if (size.width <= 0 || size.height <= 0) return 0f
    val w = bounds.width.coerceAtLeast(1f)
    val h = bounds.height.coerceAtLeast(1f)
    return minOf(size.width / w, size.height / h) * 0.9f
}

private inline fun zoomBy(
    factor: Float, size: Size, min: Float, max: Float, scale: Float, offset: Offset,
    apply: (Float, Offset) -> Unit,
) {
    val center = Offset(size.width / 2, size.height / 2)
    val newScale = (scale * factor).coerceIn(min, max)
    apply(newScale, center - (center - offset) * (newScale / scale))
}

/**
 * A train as a navigation arrow whose tip points along [direction] (unit vector), filled
 * with the line colour and outlined so it stays visible on the track of the same colour.
 * Without a direction (unknown track) it falls back to a dot.
 */
private fun DrawScope.drawTrain(center: Offset, direction: Offset, length: Float, color: Color, own: Boolean) {
    if (direction == Offset.Zero) {
        drawCircle(Color.White, length * 0.55f, center)
        drawCircle(color, length * 0.4f, center)
        return
    }
    val d = direction * length
    val n = Offset(-direction.y, direction.x) * length
    val arrow = Path().apply {
        moveTo(center.x + d.x, center.y + d.y)                                       // tip
        lineTo(center.x - d.x * 0.7f + n.x * 0.75f, center.y - d.y * 0.7f + n.y * 0.75f)
        lineTo(center.x - d.x * 0.3f, center.y - d.y * 0.3f)                          // notch
        lineTo(center.x - d.x * 0.7f - n.x * 0.75f, center.y - d.y * 0.7f - n.y * 0.75f)
        close()
    }
    val outline = Stroke(width = length * 0.28f, join = StrokeJoin.Round)
    drawPath(arrow, Color.White, style = outline)
    drawPath(arrow, color)
    if (own) drawPath(arrow, Color(0xFF212121), style = Stroke(width = length * 0.14f, join = StrokeJoin.Round))
}

/**
 * Station name on a translucent pill beside the dot: left, right, above or below, whichever
 * is first clear of the names already in [taken] (current, next and destination often sit
 * next to each other and used to overlap).
 */
private fun DrawScope.drawLabel(layout: TextLayoutResult, at: Offset, radius: Float, background: Color, taken: MutableList<Rect>) {
    val pad = 3.dp.toPx()
    val w = layout.size.width.toFloat()
    val h = layout.size.height.toFloat()
    val options = listOf(
        Offset(at.x - w - radius - 2 * pad, at.y - h / 2f),
        Offset(at.x + radius + 2 * pad, at.y - h / 2f),
        Offset(at.x - w / 2f, at.y - radius - pad - h),
        Offset(at.x - w / 2f, at.y + radius + pad),
    )
    fun box(o: Offset) = Rect(o.x - pad, o.y - pad / 2, o.x + w + pad, o.y + h + pad / 2)
    val topLeft = options.firstOrNull { o -> taken.none { it.overlaps(box(o)) } } ?: options.first()
    taken += box(topLeft)
    drawRoundRect(
        background.copy(alpha = 0.8f),
        topLeft = topLeft - Offset(pad, pad / 2),
        size = Size(layout.size.width + 2 * pad, layout.size.height + pad),
        cornerRadius = CornerRadius(pad * 2),
    )
    drawText(layout, topLeft = topLeft)
}
