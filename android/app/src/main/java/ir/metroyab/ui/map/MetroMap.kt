package ir.metroyab.ui.map

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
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
import ir.metroyab.R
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
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    var size by remember { mutableStateOf(Size.Zero) }
    var scale by remember { mutableFloatStateOf(0f) }        // pixels per metre; 0 = not fitted yet
    var offset by remember { mutableStateOf(Offset.Zero) }   // screen position of world origin
    var follow by remember { mutableStateOf(true) }
    var showNames by rememberSaveable { mutableStateOf(true) }
    var showTrainsWanted by rememberSaveable { mutableStateOf(false) }
    val showTrains = showTrainsWanted && liveTrainsAllowed
    // Scheduled positions of all trains, refreshed every few seconds while shown.
    val trains by produceState(emptyList<TrainPosition>(), showTrains, timetable) {
        while (showTrains && timetable != null) {
            val now = System.currentTimeMillis()
            value = timetable.positions(TehranClock.dayType(now), TehranClock.secondOfDay(now))
            delay(3_000)
        }
        value = emptyList()
    }

    // Re-evaluate the marker twice a second so it keeps gliding while the train moves.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(500)
            value = System.currentTimeMillis()
        }
    }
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
    // Glide between positions, but jump straight to the first fix (no sweep across the city).
    val markerAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var markerShown by remember { mutableStateOf(false) }
    LaunchedEffect(markerTarget) {
        when {
            markerTarget == null -> markerShown = false
            !markerShown -> { markerAnim.snapTo(markerTarget); markerShown = true }
            else -> markerAnim.animateTo(markerTarget, tween(900, easing = LinearEasing))
        }
    }
    val marker = markerAnim.value

    val pulse = rememberInfiniteTransition(label = "pulse")
    val pulsePhase by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "phase")

    val fitScale = remember(size, geometry) { fitScale(geometry.bounds, size) }
    val coreScale = remember(size, geometry) { fitScale(geometry.coreBounds, size) }
    if (scale == 0f && coreScale > 0f) {
        // Start where the names can be read (they are on by default), centred on the core.
        val readable = with(density) { COMFORT_NAME_HEIGHT.toPx() } / WORLD_NAME_HEIGHT
        scale = if (showNames) maxOf(coreScale, readable) else coreScale
        offset = Offset(size.width / 2, size.height / 2) - geometry.coreBounds.center * scale
    }
    // In follow mode the marker is kept in the centre; otherwise the user's pan applies.
    val effectiveOffset = if (follow && hasMarker && scale > 0f) {
        Offset(size.width / 2, size.height / 2) - marker * scale
    } else offset

    val minScale = fitScale * 0.5f
    val maxScale = fitScale * 40f
    // Gesture handlers are installed once; read the latest values through these.
    val currentOffset by rememberUpdatedState(effectiveOffset)
    val currentScale by rememberUpdatedState(scale)
    val currentMin by rememberUpdatedState(minScale)
    val currentMax by rememberUpdatedState(maxScale)

    // First fix of the position: zoom in on it.
    LaunchedEffect(hasMarker, fitScale) {
        if (hasMarker && follow && fitScale > 0f) scale = scale.coerceAtLeast(fitScale * FOLLOW_ZOOM)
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
    val placements: Map<Int, LabelPlacement> = remember(geometry, names) {
        val sizes = names.mapValues { (_, l) -> Size(l.size.width * worldPerTextPx, l.size.height * worldPerTextPx) }
        val order = geometry.points.keys.sortedWith(compareBy({ it !in geometry.interchanges }, { it }))
        LabelPlacer(
            points = geometry.points,
            segments = geometry.segments.flatMap { geometry.polyline(it).zipWithNext() },
            gap = NAME_GAP, dotRadius = DOT_OBSTACLE,
        ).place(sizes, order)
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

    Box(modifier) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged { size = Size(it.width.toFloat(), it.height.toFloat()) }
                .pointerInput(geometry) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val old = currentScale
                        if (old <= 0f) return@detectTransformGestures
                        val newScale = (old * zoom).coerceIn(currentMin, currentMax)
                        // Zoom around the fingers, then apply the pan.
                        offset = centroid - (centroid - currentOffset) * (newScale / old) + pan
                        scale = newScale
                        if (pan != Offset.Zero || zoom != 1f) follow = false
                    }
                }
                .pointerInput(geometry) {
                    detectTapGestures { tap ->
                        val radius = with(density) { 28.dp.toPx() }
                        val hit = geometry.points.minByOrNull { (_, p) ->
                            (p * currentScale + currentOffset - tap).getDistance()
                        }?.takeIf { (_, p) -> (p * currentScale + currentOffset - tap).getDistance() <= radius }
                        onStationTap(hit?.key)
                    }
                },
        ) {
            if (scale <= 0f) return@Canvas
            val toScreen = { p: Offset -> p * scale + effectiveOffset }
            val dimOthers = pathStations.isNotEmpty()
            // Shrink dots and tracks when zoomed out so the centre does not turn into a blob.
            val detail = (scale * DETAIL_DISTANCE_M / 40.dp.toPx()).coerceIn(0.35f, 1f)
            val lineWidth = 5.dp.toPx() * detail.coerceAtLeast(0.6f)

            // 1) tracks
            for (s in geometry.segments) {
                val onPath = s.from in pathStations && s.to in pathStations
                val color = Color(s.color.toInt()).copy(alpha = if (dimOthers && !onPath) 0.25f else 1f)
                val width = if (onPath) lineWidth * 1.6f else lineWidth
                for ((a, b) in geometry.polyline(s).zipWithNext()) {
                    drawLine(color, toScreen(a), toScreen(b), strokeWidth = width, cap = StrokeCap.Round)
                }
            }

            // 2) station names (world-scaled), then dots
            val important = setOfNotNull(estimate.stationId, estimate.nextStationId, destinationId, selectedStationId)
            val namesReadable = WORLD_NAME_HEIGHT * scale >= MIN_NAME_HEIGHT.toPx()
            val placedNames = showNames && namesReadable
            if (placedNames) {
                val textScale = scale * worldPerTextPx
                for ((id, placement) in placements) {
                    val emphasised = id in important
                    val layout = (if (emphasised) boldWorldLabels[id] else names[id]) ?: continue
                    val o = toScreen(placement.origin)
                    if (o.x < -size.width || o.y < -size.height || o.x > 2 * size.width || o.y > 2 * size.height) continue
                    withTransform({
                        translate(o.x, o.y)
                        rotate(placement.rotationDeg, pivot = Offset.Zero)
                        scale(textScale, textScale, pivot = Offset.Zero)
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

            // 3) our train and "you are here" are two marks: the train where the timetable and its
            // delay put it, the pulsing dot where the cells put us. Only when both agree (we
            // know the station and the train is about there) do they sit on top of each other.
            val ownColor = ownTrain?.let { lineColor(it.train.lineId) }
            val together = hasMarker && ownPosition != null &&
                (ownPosition.position - marker).getDistance() <= OWN_TRAIN_SNAP
            if (ownPosition != null && ownColor != null && !together) {
                drawTrain(toScreen(ownPosition.position), ownPosition.direction, 10.dp.toPx(), ownColor, own = true)
            }
            if (hasMarker) {
                val m = toScreen(marker)
                val base = 9.dp.toPx()
                drawCircle(colors.primary.copy(alpha = 0.45f * (1 - pulsePhase)), base + 22.dp.toPx() * pulsePhase, m)
                if (together && ownColor != null && ownPosition != null) {
                    val heading = markerPoint?.direction?.takeIf { it != Offset.Zero } ?: ownPosition.direction
                    drawTrain(m, heading, 14.dp.toPx(), ownColor, own = true)
                    drawCircle(Color.White, 5.dp.toPx(), m)
                    drawCircle(colors.primary, 4.dp.toPx(), m)
                } else {
                    drawCircle(Color.White, base + 2.dp.toPx(), m)
                    drawCircle(colors.primary, base, m)
                }
            }
        }

        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            SmallFloatingActionButton(onClick = { zoomBy(1.6f, size, minScale, maxScale, scale, effectiveOffset) { s, o -> scale = s; offset = o } }) {
                Icon(Icons.Default.Add, null)
            }
            SmallFloatingActionButton(onClick = { zoomBy(1 / 1.6f, size, minScale, maxScale, scale, effectiveOffset) { s, o -> scale = s; offset = o } }) {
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
                        zoomBy(wanted / scale, size, minScale, maxScale, scale, effectiveOffset) { s, o -> scale = s; offset = o }
                    }
                },
                containerColor = if (showNames) colors.primaryContainer else colors.surfaceVariant,
            ) { Icon(Icons.Default.TextFields, stringResource(R.string.map_toggle_names)) }
            if (timetable != null && !timetable.isEmpty) {
                SmallFloatingActionButton(
                    onClick = { if (liveTrainsAllowed) showTrainsWanted = !showTrainsWanted else onTrainsLocked() },
                    containerColor = if (showTrains) colors.primaryContainer else colors.surfaceVariant,
                ) { Icon(Icons.Default.DirectionsSubway, stringResource(R.string.map_toggle_trains)) }
            }
            if (hasMarker) {
                SmallFloatingActionButton(
                    onClick = {
                        follow = true
                        scale = scale.coerceAtLeast(fitScale * FOLLOW_ZOOM)
                    },
                    containerColor = if (follow) colors.primaryContainer else colors.surfaceVariant,
                ) { Icon(Icons.Default.MyLocation, null) }
            }
        }
    }
}

private const val DETAIL_DISTANCE_M = 1_000f  // full-size dots once one hop spans 40 dp
private val UNDER_CONSTRUCTION = Color(0xFF7B2D4E)  // dark ring, as on the official map
private const val WORLD_NAME_HEIGHT = 300f    // station-name line height in world units (0.3 hop)
private const val NAME_GAP = 230f             // station centre -> name, world units
private const val DOT_OBSTACLE = 130f         // station dot size the names keep clear of
private val MIN_NAME_HEIGHT = 7.dp            // below this the names are unreadable: hide them
private val COMFORT_NAME_HEIGHT = 12.dp       // zoom target when the user switches names on
private const val FOLLOW_ZOOM = 5f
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
