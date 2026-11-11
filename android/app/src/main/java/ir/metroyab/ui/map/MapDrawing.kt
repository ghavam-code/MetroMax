package ir.metroyab.ui.map

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import ir.metroyab.engine.Estimate
import ir.metroyab.schedule.TrainMatch
import ir.metroyab.schedule.TrainPosition
import ir.metroyab.model.MetroNetwork
import kotlinx.coroutines.delay

/**
 * A train as a navigation arrow whose tip points along [direction] (unit vector), filled
 * with the line colour and outlined so it stays visible on the track of the same colour.
 * Without a direction (unknown track) it falls back to a dot.
 */
internal fun DrawScope.drawTrain(center: Offset, direction: Offset, length: Float, color: Color, own: Boolean) {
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
internal fun DrawScope.drawLabel(layout: TextLayoutResult, at: Offset, radius: Float, background: Color, taken: MutableList<Rect>) {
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


/** Everything one frame of the map is drawn from. */
internal class MapFrame(
    val network: MetroNetwork,
    val geometry: MapGeometry,
    val colors: ColorScheme,
    val scale: Float,
    /** Screen position of the world origin. */
    val o0: Offset,
    val size: Size,
    val geographic: Boolean,
    val hideNetwork: Boolean,
    val pathStations: Set<Int>,
    val estimate: Estimate,
    val destinationId: Int?,
    val selectedStationId: Int?,
    val passedStations: Set<Int>,
    val hasMarker: Boolean,
    val ownTrain: TrainMatch?,
    val trains: List<TrainPosition>,
    val baseMap: BaseMap?,
    val baseImage: BaseMap.RenderedBase?,
    val borders: Borders?,
    val labels: MapLabels,
    val showNames: Boolean,
    /** Shrink dots and tracks when zoomed out so the centre does not turn into a blob. */
    val detail: Float,
    val lineWidth: Float,
    val brtDash: PathEffect,
    /** What a planned way adds on top of the network (walks, its two ends); null on the live map. */
    val overlay: MapOverlay? = null,
) {
    val toScreen = { p: Offset -> p * scale + o0 }
    val dimOthers = pathStations.isNotEmpty()
    val textMeasurer get() = labels.textMeasurer
    val names get() = labels.names
    val boldLabels get() = labels.boldLabels
    val boldWorldLabels get() = labels.boldWorldLabels
    val metroNames get() = labels.metroNames
    val worldPerTextPx get() = labels.worldPerTextPx
    val placements get() = labels.placements
    val placeStyle get() = labels.placeStyle
}

/** Draws the map: borders and city under everything, then tracks and stations, then the scheduled trains. */
internal fun DrawScope.drawMap(f: MapFrame) {
    drawBorders(f)
    drawCityBase(f)
    if (!f.hideNetwork) {
        drawTracks(f)
        drawStations(f)
    }
    drawTrains(f)
    drawOverlay(f)
}

/** Borders of the provinces and their cities: always drawn on the real map, under everything. */
private fun DrawScope.drawBorders(f: MapFrame) = with(f) {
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
}

/** The city under the metro: roads (fainter the smaller), then the districts' names. */
private fun DrawScope.drawCityBase(f: MapFrame) = with(f) {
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
}

/** The tracks of every line (dimmed off the planned path). */
private fun DrawScope.drawTracks(f: MapFrame) = with(f) {
            for (s in geometry.segments) {
                val onPath = s.from in pathStations && s.to in pathStations
                val color = Color(s.color.toInt()).copy(alpha = if (dimOthers && !onPath) 0.25f else 1f)
                val width = (if (onPath) lineWidth * 1.6f else lineWidth) * if (s.brt) BRT_WIDTH else if (s.closed) 0.7f else 1f
                val dash = if (s.brt || s.closed) brtDash else null
                for ((a, b) in geometry.polyline(s).zipWithNext()) {
                    drawLine(color, toScreen(a), toScreen(b), strokeWidth = width, cap = StrokeCap.Round, pathEffect = dash)
                }
            }
}

/** Station names (world-scaled, or fixed-size when zoomed out) and the dots, destination and selection rings. */
private fun DrawScope.drawStations(f: MapFrame) = with(f) {
            val important = setOfNotNull(estimate.stationId, estimate.nextStationId, destinationId, selectedStationId) + (overlay?.labelled ?: emptySet())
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
                if (id in geometry.closedStations) {
                    // Not open yet: a grey dot with the "no entry" sign (red ring, slash).
                    drawCircle(Color(0xFFBDBDBD), r, c)
                    drawCircle(Color(0xFFD32F2F), r * 1.5f, c, style = Stroke(1.6.dp.toPx() * detail))
                    val k = r * 1.06f
                    drawLine(Color(0xFFD32F2F), c + Offset(-k, k), c + Offset(k, -k), strokeWidth = 1.6.dp.toPx() * detail)
                } else if (id in passedStations) {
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

/** Scheduled trains as arrows pointing where they are heading (ours is drawn on the marker layer). */
private fun DrawScope.drawTrains(f: MapFrame) = with(f) {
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

/**
 * A planned way drawn over the map: the walks (dotted), the two ends (A: where it starts, B: where it ends) and the
 * stations whose names are shown. The metro and BRT rides are the map's own highlighted tracks ([MapFrame.pathStations]).
 */
class MapOverlay(
    /** Each walk as two points of the world. */
    val walks: List<Pair<Offset, Offset>>,
    /** The two ends: the point and its letter. */
    val ends: List<Pair<Offset, String>>,
    /** Stations whose names are always shown (where the way boards, changes and leaves). */
    val labelled: Set<Int> = emptySet(),
)

private val WALK_COLOR = Color(0xFFE65100)

private fun DrawScope.drawOverlay(f: MapFrame) = with(f) {
    val o = overlay ?: return@with
    val width = 3.5.dp.toPx()
    val dots = PathEffect.dashPathEffect(floatArrayOf(width * 0.6f, width * 2.2f))
    for ((a, b) in o.walks) {
        drawLine(WALK_COLOR, toScreen(a), toScreen(b), strokeWidth = width, cap = StrokeCap.Round, pathEffect = dots)
    }
    for ((p, letter) in o.ends) {
        val c = toScreen(p)
        drawCircle(Color.White, 13.dp.toPx(), c)
        drawCircle(if (letter == "A") Color(0xFF2E7D32) else Color(0xFFC62828), 11.dp.toPx(), c)
        val layout = textMeasurer.measure(letter, TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold))
        drawText(layout, topLeft = Offset(c.x - layout.size.width / 2f, c.y - layout.size.height / 2f))
    }
}
