package ir.metromax.ui.map

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.data.settings.AppLocale
import ir.metromax.engine.Estimate
import ir.metromax.model.AppLanguage
import ir.metromax.model.MetroNetwork
import ir.metromax.schedule.TrainMatch
import ir.metromax.schedule.TrainPosition
import kotlin.math.atan2

/**
 * A train as a navigation arrow whose tip points along [direction] (unit vector), filled
 * with the line colour and outlined so it stays visible on the track of the same colour.
 * Without a direction (unknown track) it falls back to a dot.
 */
internal fun DrawScope.drawTrain(
    center: Offset,
    direction: Offset,
    length: Float,
    color: Color,
    own: Boolean,
    outline: Color = Color.White
) {
    drawGlyph(center, direction, length, color, ARROW, own, outline)
}

/**
 * How big the trains and the trains' signs are drawn at [scale]: their full size where the names are comfortable to
 * read, in proportion below that (zoomed out they shrink with the map, as the names do), a little larger zoomed in.
 */
internal fun DrawScope.mapScaleFactor(scale: Float): Float =
    (scale / (COMFORT_NAME_HEIGHT.toPx() / WORLD_NAME_HEIGHT)).coerceAtMost(MAX_MAP_SCALE_FACTOR)

private const val METRO_ICON_SCALE = 0.6f
private const val MAX_MAP_SCALE_FACTOR = 1.4f

/** The outline of the trains: white on the dark map, black on the light one (owner, Nov 2026). */
internal fun trainOutline(surface: Color): Color =
    if (surface.luminance() < 0.5f) Color.White else Color.Black

/**
 * An express train (EXP: calls at some stations only, owner Nov 2026): red, as a long arrow with barbs and a forked
 * tail, the shape the owner sent, bigger than the others so it stands out among them.
 */
internal fun DrawScope.drawExpressTrain(
    center: Offset,
    direction: Offset,
    length: Float,
    outline: Color = Color.White
) {
    drawGlyph(
        center,
        direction,
        length * EXPRESS_SIZE,
        EXPRESS_RED,
        EXPRESS_ARROW,
        own = false,
        outline
    )
}

/**
 * A glyph given as points (x along [direction], y across it, both in units of [length]) at [center]: filled with
 * [color], outlined in white so it stays visible on a track of the same colour. Without a direction, a dot.
 */
private fun DrawScope.drawGlyph(
    center: Offset,
    direction: Offset,
    length: Float,
    color: Color,
    shape: List<Offset>,
    own: Boolean,
    outline: Color,
) {
    if (direction == Offset.Zero) {
        drawCircle(outline, length * 0.55f, center)
        drawCircle(color, length * 0.4f, center)
        return
    }
    val d = direction * length
    val n = Offset(-direction.y, direction.x) * length
    val glyph = Path().apply {
        shape.forEachIndexed { i, (x, y) ->
            val px = center.x + d.x * x + n.x * y
            val py = center.y + d.y * x + n.y * y
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }
    drawPath(glyph, outline, style = Stroke(width = length * 0.28f, join = StrokeJoin.Round))
    drawPath(glyph, color)
    if (own) drawPath(
        glyph,
        Color(0xFF212121),
        style = Stroke(width = length * 0.14f, join = StrokeJoin.Round)
    )
}

/** The ordinary train: a navigation arrow (tip, wing, notch, wing). */
private val ARROW =
    listOf(Offset(1f, 0f), Offset(-0.7f, 0.75f), Offset(-0.3f, 0f), Offset(-0.7f, -0.75f))

/** The express train: tip, barb, shaft, forked tail, shaft, barb (traced from the owner's picture). */
private val EXPRESS_ARROW = listOf(
    Offset(1f, 0f), Offset(-0.05f, 0.62f), Offset(0.14f, 0.32f), Offset(-1f, 0.42f),
    Offset(-0.12f, 0f), Offset(-1f, -0.41f), Offset(0.14f, -0.30f), Offset(-0.05f, -0.62f),
)
private val EXPRESS_RED = Color(0xFFE53935)
private const val EXPRESS_SIZE = 1.3f

/** Blend transfers once so sharing a stop never makes its background more opaque. */
internal fun nameplateTint(network: MetroNetwork, colors: ColorScheme, id: Int): Color {
    val lines = network.linesOf(id)
    val wash = colors.surface.copy(alpha = 0.15f)
    if (lines.isEmpty()) return wash
    var tint = Color(lines.first().color.toInt())
    for (i in 1 until lines.size) {
        tint = lerp(tint, Color(lines[i].color.toInt()), 1f / (i + 1))
    }
    val opacity = if (colors.surface.luminance() < NIGHT_THRESHOLD) 0.12f else 0.09f
    return tint.copy(alpha = opacity).compositeOver(wash)
}

/** A single translucent layer under the badge and name, with no outline or shadow. */
private fun DrawScope.drawNameplate(box: Rect, line: Float, tint: Color) {
    drawRoundRect(tint, box.topLeft, box.size, CornerRadius(line * 0.3f))
}

/** At overview zoom only important stops get a fixed-size sign. */
private fun DrawScope.drawLabel(
    layout: TextLayoutResult,
    at: Offset,
    radius: Float,
    tint: Color,
    ink: Color,
    taken: MutableList<Rect>
) {
    val pad = 3.dp.toPx()
    val w = layout.size.width + 2 * pad
    val h = layout.size.height + pad
    val options = listOf(
        Rect(at.x - w - radius, at.y - h / 2, at.x - radius, at.y + h / 2),
        Rect(at.x + radius, at.y - h / 2, at.x + radius + w, at.y + h / 2),
        Rect(at.x - w / 2, at.y - radius - h, at.x + w / 2, at.y - radius),
        Rect(at.x - w / 2, at.y + radius, at.x + w / 2, at.y + radius + h),
    )
    val content = options.firstOrNull { box -> taken.none { it.overlaps(box) } } ?: options.first()
    val plate = Rect(
        minOf(content.left, at.x), minOf(content.top, at.y),
        maxOf(content.right, at.x), maxOf(content.bottom, at.y)
    )
    taken += plate
    drawNameplate(plate, h, tint)
    drawText(layout, color = ink, topLeft = content.topLeft + Offset(pad, pad / 2))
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
    val tints: Map<Int, Color>,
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
    /** Visible map rectangle in this canvas's pixels; defaults to the whole canvas. */
    val clip: Rect = Rect(0f, 0f, size.width, size.height),
    /** False when a layer above the trains will paint the names. */
    val drawNames: Boolean = true,
    /** False when that upper layer will also paint the neighbourhood names. */
    val drawPlaces: Boolean = true,
    /** Button rail, GPS halo and train arrows, in this canvas's pixels. */
    val avoid: List<Rect> = emptyList(),
    /** Reuses the last placement when this recording has not changed. */
    val nameCache: NameDrawCache? = null,
) {
    fun toScreen(p: Offset) = p * scale + o0
    val visible = Rect(-o0 / scale, (Offset(size.width, size.height) - o0) / scale)
        .inflate((lineWidth + 4f) / scale)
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
    if (f.geographic) {
        drawRect(if (f.colors.surface.luminance() < NIGHT_THRESHOLD) NightCity else DayCity)
    }
    drawBorders(f)
    drawCityBase(f)
    if (!f.hideNetwork) {
        drawTracks(f)
        drawStations(f)
    }
}

/** Borders of the provinces and their cities: always drawn on the real map, under everything. */
private fun DrawScope.drawBorders(f: MapFrame) = with(f) {
    if (geographic) borders?.items?.let { all ->
        val dash =
            PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx() / scale, 6.dp.toPx() / scale))
        withTransform({
            translate(o0.x, o0.y)
            scale(f.scale, f.scale, pivot = Offset.Zero)
        }) {
            for (b in all) {
                if (b.province && visible.intersectsTrack(b.bounds)) drawPath(
                    b.path, colors.tertiary.copy(alpha = 0.85f),
                    style = Stroke(width = 2.2.dp.toPx() / scale, pathEffect = dash)
                )
            }
            // The cities' borders too, fainter and thinner.
            for (b in all) {
                if (!b.province && visible.intersectsTrack(b.bounds)) drawPath(
                    b.path,
                    colors.onSurface.copy(alpha = 0.35f),
                    style = Stroke(width = 1.dp.toPx() / scale)
                )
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
        if (drawPlaces) drawPlaceNames(f, emptyList())
    }
}

/** Neighbourhood names, kept off the station names already placed. */
internal fun DrawScope.drawPlaceNames(f: MapFrame, occupied: List<Rect>) = with(f) {
    val map = baseMap ?: return@with
    if (!geographic) return@with
    val taken = occupied.toMutableList()
    var drawn = 0
    val english = AppLocale.current == AppLanguage.ENGLISH
    for (place in map.places) {
        if (drawn >= 40) break
        if (scale < PLACE_MIN_SCALE[place.kind.coerceIn(0, 4)]) continue
        val c = toScreen(Offset(place.x, place.y))
        if (c.x < 0 || c.y < 0 || c.x > size.width || c.y > size.height) continue
        val layout = labels.placeLayout(place.shown(english))
        val raw = Rect(
            c.x - layout.size.width / 2f, c.y - layout.size.height / 2f,
            c.x + layout.size.width / 2f, c.y + layout.size.height / 2f
        ).inflate(4f)
        val box = LabelScreenFit.fittedBox(raw, clip, c)
        if (taken.any { it.overlaps(box) } || avoid.any { it.overlaps(box) }) continue
        taken += box
        drawn++
        drawText(layout, topLeft = Offset(box.left + 4f, box.top + 4f))
    }
}

/** The tracks of every line (dimmed off the planned path). One path per hop keeps a pad rebuild cheap. */
private fun DrawScope.drawTracks(f: MapFrame) = with(f) {
    val path = Path()
    for (track in geometry.tracks) {
        if (!visible.intersectsTrack(track.bounds)) continue
        val s = track.segment
        val onPath = s.from in pathStations && s.to in pathStations
        val color = Color(s.color.toInt()).copy(alpha = if (dimOthers && !onPath) 0.25f else 1f)
        val width =
            (if (onPath) lineWidth * 1.6f else lineWidth) * if (s.brt) BRT_WIDTH else if (s.closed) 0.7f else 1f
        val dash = if (s.brt || s.closed) brtDash else null
        val points = track.points
        if (points.size < 2) continue
        val edged = geographic && dash == null && (!dimOthers || onPath)
        val edge = width + TRACK_EDGE.dp.toPx() * detail
        path.reset()
        val start = toScreen(points[0])
        path.moveTo(start.x, start.y)
        for (i in 1 until points.size) {
            val point = toScreen(points[i])
            path.lineTo(point.x, point.y)
        }
        // Outline the entire track first so bends do not acquire a white seam.
        if (edged) {
            drawPath(path, Color.White, style = Stroke(width = edge, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawPath(
            path,
            color,
            style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash),
        )
    }
}

/**
 * Station names and the dots, destination and selection rings. The names are drawn at the map's scale whatever the
 * zoom (owner, Nov 2026): zooming out shrinks them with the map instead of hiding them, so they keep their place
 * beside the lines and the trains' signs. Switched off, only the important names show, at a fixed size.
 */
private fun DrawScope.drawStations(f: MapFrame) = with(f) {
    val important = setOfNotNull(
        estimate.stationId,
        estimate.nextStationId,
        destinationId,
        selectedStationId
    ) + (overlay?.labelled ?: emptySet())
    val placedNames = showNames
    if (placedNames && drawNames) {
        drawPlacedNames(f)
    } else if (!placedNames) {
        val taken = mutableListOf<Rect>()
        for (id in important) {
            val layout = boldLabels[id] ?: continue
            val c = toScreen(geometry.points[id] ?: continue)
            val clearance = when {
                hasMarker && id == estimate.stationId -> 14.dp.toPx()
                id == destinationId || id == selectedStationId -> (if (id in geometry.interchanges) 18.dp else 10.dp).toPx()
                id in geometry.interchanges -> 11.dp.toPx() * detail
                else -> 5.dp.toPx() * detail
            }
            drawLabel(layout, c, clearance, tints.getValue(id), colors.onSurface, taken)
        }
    }
    for ((id, p) in geometry.points) {
        val c = toScreen(p)
        if (c.x < -50 || c.y < -50 || c.x > size.width + 50 || c.y > size.height + 50) continue
        val interchange = id in geometry.interchanges
        val baseRadius = (if (interchange) 6.dp else 4.dp).toPx() * detail
        if (id in geometry.brtStations) {
            // The bus-stop sign: a small square, smaller than a metro station.
            val r = baseRadius
            val h = r * 0.8f
            drawRect(Color.White, c - Offset(h, h), Size(2 * h, 2 * h))
            drawRect(
                Color(0xFF263238),
                c - Offset(h, h),
                Size(2 * h, 2 * h),
                style = Stroke(1.2.dp.toPx() * detail)
            )
            if (id == destinationId) drawCircle(
                Color(0xFF2E7D32),
                r + 5.dp.toPx(),
                c,
                style = Stroke(3.dp.toPx())
            )
            if (id == selectedStationId) drawCircle(
                colors.primary,
                r + 4.dp.toPx(),
                c,
                style = Stroke(2.dp.toPx())
            )
            continue
        }
        // Match the nameplate height at reading zoom, with a cap for deep zoom.
        val r = baseRadius * METRO_ICON_SCALE
        val badgeRadius = if (placedNames && id in placements) {
            val target = if (interchange) 220f * scale / TRANSFER_SCALE else 155f * scale
            target.coerceIn(baseRadius, 10.dp.toPx()) * METRO_ICON_SCALE
        } else r
        drawCircle(Color.White, r, c)
        if (id in geometry.closedStations) {
            // Not open yet: a grey dot with the "no entry" sign (red ring, slash).
            drawCircle(Color(0xFFBDBDBD), r, c)
            drawCircle(Color(0xFFD32F2F), r * 1.5f, c, style = Stroke(1.6.dp.toPx() * detail))
            val k = r * 1.06f
            drawLine(
                Color(0xFFD32F2F),
                c + Offset(-k, k),
                c + Offset(k, -k),
                strokeWidth = 1.6.dp.toPx() * detail
            )
        } else if (id in passedStations) {
            // Run through on this ride: grey dot, struck through.
            drawCircle(Color(0xFF9E9E9E), r, c)
            val k = r * 1.6f
            drawLine(
                Color(0xFF616161),
                c + Offset(-k, k),
                c + Offset(k, -k),
                strokeWidth = 2.dp.toPx() * detail
            )
        } else if (id in geometry.passOnly) {
            drawCircle(UNDER_CONSTRUCTION, r, c, style = Stroke(2.5.dp.toPx() * detail))
        } else {
            drawStationBadge(c, badgeRadius, network.linesOf(id))
        }
        val halo = if (interchange) badgeRadius * 2 else badgeRadius
        if (id == destinationId) drawCircle(
            Color(0xFF2E7D32),
            halo + 5.dp.toPx(),
            c,
            style = Stroke(3.dp.toPx())
        )
        if (id == selectedStationId) drawCircle(
            colors.primary,
            halo + 4.dp.toPx(),
            c,
            style = Stroke(2.dp.toPx())
        )

    }
}

/**
 * Places every visible station name, including turned ones, inside [MapFrame.clip] without moving
 * the station. Drawn again above the trains so a passing arrow does not hide the name.
 */
internal fun DrawScope.drawPlacedNames(f: MapFrame) {
    with(f) {
    if (!showNames) return@with
    val important = setOfNotNull(
        estimate.stationId,
        estimate.nextStationId,
        destinationId,
        selectedStationId
    ) + (overlay?.labelled ?: emptySet())
    val cache = nameCache
    val placed = if (cache != null) {
        cache.namesFor(
            NameDrawCache.Key(scale, o0, clip, labels, important, avoid, drawPlaces),
        ) { placeVisibleNames(f, important) }
    } else {
        placeVisibleNames(f, important)
    }
    for (item in placed.first) {
        val placement = item.placement
        withTransform({
            translate(item.origin.x, item.origin.y)
            rotate(placement.rotationDeg, pivot = Offset.Zero)
            scale(item.labelScale, item.labelScale, pivot = Offset.Zero)
        }) {
            drawNameplate(placement.plate, WORLD_NAME_HEIGHT * item.k, tints.getValue(item.id))
            val unit = worldPerTextPx * item.k
            val left = (placement.contentSize.width - item.layout.size.width * unit) / 2
            val top = (placement.contentSize.height - item.layout.size.height * unit) / 2
            withTransform({
                translate(left, top)
                scale(unit, unit, pivot = Offset.Zero)
            }) { drawText(item.layout, color = colors.onSurface) }
        }
    }
    if (drawPlaces) drawPlaceNames(f, placed.second)
    }
}

/** Collision and edge fitting for the names inside this recording. */
private fun DrawScope.placeVisibleNames(
    f: MapFrame,
    important: Set<Int>,
): Pair<List<CachedName>, List<Rect>> = with(f) {
    val drawn = ArrayList<FittedName>()
    val moving = ArrayList<SeparateLabel>()
    for ((id, placement) in placements) {
        if (!visible.overlaps(labels.worldBox(id, f.scale) ?: continue)) continue
        val isBrt = id in geometry.brtStations
        val emphasised = id in important
        val big = metroNames[id]
        val layout = (if (emphasised) boldWorldLabels[id] else big ?: names[id]) ?: continue
        val ratio = labels.ratio(id, f.scale)
        val k = stationLabelScale(big != null, isBrt, geographic)
        val labelScale = f.scale * ratio
        val station = toScreen(geometry.points.getValue(id))
        val origin = toScreen(placement.anchoredOrigin(geometry.points.getValue(id), ratio))
        val fitted = LabelScreenFit.fittedOrigin(
            origin, placement.rotationDeg, placement.plate, labelScale, clip, station
        )
        val priority = namePriority(id, important)
        drawn += FittedName(
            id, placement, layout, k, labelScale, fitted, station, priority,
        )
        moving += SeparateLabel(priority, fitted, placement.rotationDeg, placement.plate, labelScale, station)
    }
    LabelSeparate.separate(moving, clip, avoid)
    val occupied = ArrayList<Rect>(drawn.size)
    val ready = ArrayList<CachedName>(drawn.size)
    for (i in drawn.indices) {
        val item = drawn[i]
        val placed = moving[i]
        if (placed.hidden) continue
        occupied += placed.box()
        ready += CachedName(item.id, item.placement, item.layout, item.k, item.labelScale, placed.origin)
    }
    ready to occupied
}

/** Higher stays put when two names meet after an edge inset. */
private fun MapFrame.namePriority(id: Int, important: Set<Int>): Int = when {
    id == destinationId || id in (overlay?.labelled ?: emptySet()) -> 5
    id == estimate.stationId || id == selectedStationId -> 4
    id in geometry.interchanges -> 3
    id in pathStations -> 2
    else -> 1
}

private class FittedName(
    val id: Int,
    val placement: LabelPlacement,
    val layout: TextLayoutResult,
    val k: Float,
    val labelScale: Float,
    var origin: Offset,
    val station: Offset,
    val priority: Int,
)

internal class ProjectedTrain(val position: TrainPosition, val point: TrackPoint)

/** Train positions are projected on the worker once per timetable tick, never during a drag. */
internal fun DrawScope.drawTrains(
    trains: List<ProjectedTrain>, ownTrain: TrainMatch?, network: MetroNetwork,
    scale: Float, offset: Offset, surface: Color,
) {
    val outline = trainOutline(surface)
    val length = 7.dp.toPx() * mapScaleFactor(scale)
    val margin = maxOf(20f, length * 2)
    for (item in trains) {
        val point = item.point
        val c = point.position * scale + offset
        if (c.x < -margin || c.y < -margin || c.x > size.width + margin || c.y > size.height + margin) continue
        val train = item.position.train
        if (ownTrain != null && train.pattern.id == ownTrain.train.pattern.id && train.index == ownTrain.train.index) continue
        if (train.pattern.express) drawExpressTrain(c, point.direction, length, outline)
        else {
            val color =
                network.lineById[train.lineId]?.color?.let { Color(it.toInt()) } ?: Color.Gray
            drawTrain(c, point.direction, length, color, own = false, outline = outline)
        }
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


/** At most this many footprints per walk (a long walk zoomed in would otherwise draw thousands). */
private const val MAX_STEPS = 300

internal fun DrawScope.drawOverlay(
    o: MapOverlay, scale: Float, offset: Offset, colors: ColorScheme, textMeasurer: TextMeasurer,
) {
    fun toScreen(p: Offset) = p * scale + offset
    for ((a, b) in o.walks) drawFootprints(toScreen(a), toScreen(b), colors.onSurface)
    for ((p, letter) in o.ends) {
        val c = toScreen(p)
        drawCircle(Color.White, 13.dp.toPx(), c)
        drawCircle(if (letter == "A") Color(0xFF2E7D32) else Color(0xFFC62828), 11.dp.toPx(), c)
        val layout = textMeasurer.measure(
            letter,
            TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        )
        drawText(
            layout,
            topLeft = Offset(c.x - layout.size.width / 2f, c.y - layout.size.height / 2f)
        )
    }
}

/**
 * A walk as footprints from [from] to [to] (owner, Dec 2026: like a trail of shoe prints): left and right in turn, each
 * a sole and a heel turned the way the walk goes. Spaced in dp, so zooming shows more of them, not bigger ones.
 */
private fun DrawScope.drawFootprints(from: Offset, to: Offset, color: Color) {
    val d = to - from
    val length = d.getDistance()
    val stride = 17.dp.toPx()
    if (length < stride) return
    val steps = (length / stride).toInt().coerceAtMost(MAX_STEPS)
    val unit = d / length
    val side = Offset(-unit.y, unit.x) * 4.dp.toPx()
    val degrees = Math.toDegrees(atan2(d.y, d.x).toDouble()).toFloat() + 90f
    val soleW = 4.6.dp.toPx();
    val soleH = 8.5.dp.toPx()
    val heelW = 3.8.dp.toPx();
    val heelH = 4.4.dp.toPx()
    for (i in 0 until steps) {
        val c = from + d * ((i + 0.5f) / steps) + if (i % 2 == 0) side else -side
        rotate(degrees, pivot = c) {
            // The sole ahead, the heel behind (the print points up before it is turned).
            drawOval(color, Offset(c.x - soleW / 2, c.y - soleH), Size(soleW, soleH))
            drawOval(color, Offset(c.x - heelW / 2, c.y + 1.2.dp.toPx()), Size(heelW, heelH))
        }
    }
}
