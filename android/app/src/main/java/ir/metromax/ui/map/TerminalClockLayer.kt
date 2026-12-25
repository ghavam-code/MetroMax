package ir.metromax.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.model.MetroNetwork
import ir.metromax.model.SignPlacement
import ir.metromax.schedule.ServiceDays
import ir.metromax.schedule.TerminalDepartures
import ir.metromax.schedule.Timetable
import ir.metromax.ui.components.rememberNow
import ir.metromax.ui.theme.Vazirmatn
import ir.metromax.ui.theme.lineInk
import ir.metromax.util.format.persianDigits

/**
 * The time to the next train at every terminus, over the map while the live trains are shown (owner, Nov 2026): a
 * signpost in the line's colour ([lineInk] text, the app's font at its boldest) pointing the way the train leaves, off
 * the line ([TerminalSign], the city's own [SignPlacement]s). A next train that is an express says so first: a red
 * "EXP" before the time.
 *
 * Drawn at the map's scale, like the names and the trains ([mapScaleFactor]): zooming out shrinks it with the map, it
 * is never hidden, and it keeps its place beside its station. Each sign takes the first of its places
 * ([TerminalSign.candidates]: the owner's or the general one, then around the station) that covers no station name
 * ([labels]), no other sign and no track; failing that the first clear of names and signs, then of signs; where none is
 * free it is left out. A layer of its own: it ticks once a second (only while visible, [rememberNow]) without redrawing the map.
 */
@Composable
internal fun TerminalClockLayer(
    timetable: Timetable,
    network: MetroNetwork,
    geometry: MapGeometry,
    labels: MapLabels?,
    scale: Float,
    /** Padded-canvas origin of the last recording; a pan only transforms this layer. */
    offset: Offset,
    /** Keep the countdown off the GPS dot so the time stays readable. */
    gpsPoint: Offset? = null,
    /**
     * Visible map rectangle in this canvas's pixels. Updated when the recording settles,
     * not on every pan, so a clock tick does not rebuild every station name.
     */
    clip: Rect = Rect.Zero,
) {
    val now by rememberNow(1_000)
    val days = ServiceDays.at(now)
    val nowS = days.nowS
    // Recomputed when a train has left (its clock reached zero) or every minute, not every second.
    val firstDeparture =
        remember(timetable, days.today, nowS / 60) { TerminalDepartures.next(timetable, days) }
    val next = if (firstDeparture.any { it.departS < nowS }) TerminalDepartures.next(
        timetable,
        days
    ) else firstDeparture
    // A station that ends its line alone gets the sign beyond the end; any other beside the line.
    val endsAlone = remember(network) {
        network.routes.mapNotNullTo(HashSet()) { r ->
            r.stationIds.firstOrNull()?.takeIf { network.linesOf(it).size == 1 }
                ?.let { r.lineId to it }
        }
    }
    // Name bounds change when zoom reaches the text size cap.
    // The drawn tracks (world units), to keep the signs off them.
    val tracks = remember(geometry) {
        geometry.tracks.filterNot { it.segment.brt }
    }
    val placements = geometry.plane.city.map.signPlacements
    val measurer = rememberTextMeasurer()
    val expLayout = remember(measurer) {
        measurer.measure(
            "EXP",
            TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Black, color = EXP_RED)
        )
    }
    val density = LocalDensity.current
    val nameBoxes = remember(labels, geometry, scale, clip, offset) {
        val viewClip = clip
        labels?.placements?.mapNotNull { (id, placement) ->
            val point = geometry.points[id] ?: return@mapNotNull null
            val ratio = labels.ratio(id, scale)
            val origin = placement.anchoredOrigin(point, ratio) * scale + offset
            val station = point * scale + offset
            val labelScale = scale * ratio
            val fitted = if (viewClip.width > 0f && viewClip.height > 0f) {
                LabelScreenFit.fittedOrigin(
                    origin, placement.rotationDeg, placement.plate, labelScale, viewClip, station
                )
            } else origin
            val box = LabelScreenFit.bounds(fitted, placement.rotationDeg, placement.plate, labelScale)
            if (viewClip.width > 0f && viewClip.height > 0f && !box.overlaps(viewClip)) null else box
        }.orEmpty()
    }
    val nameGrid = remember(nameBoxes) {
        LabelGrid().also { grid -> nameBoxes.forEach(grid::add) }
    }
    // Placement depends on the plate size, not on every second: 1:09 and 1:08 share a width.
    val timeLens = next.map { persianDigits(TerminalDepartures.format(it.departS - nowS)).length }
    val placed = remember(
        next, timeLens, scale, offset, clip, nameGrid, gpsPoint, endsAlone, tracks, placements, density, network, geometry
    ) {
        placeClocks(
            next, nowS, network, geometry, scale, offset, clip, nameGrid, gpsPoint,
            endsAlone, tracks, placements, measurer, expLayout, density,
        )
    }

    Canvas(Modifier
        .fillMaxSize()
        .graphicsLayer {}) {
        val k = mapScaleFactor(scale)
        val pad = 5.dp.toPx()
        val tip = 7.dp.toPx()
        val outline = 1.5.dp.toPx()
        for (sign in placed) {
            val color = sign.color
            val time = measurer.measure(
                persianDigits(TerminalDepartures.format(sign.departS - nowS)),
                TextStyle(
                    fontFamily = Vazirmatn,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = lineInk(color)
                )
            )
            val exp = if (sign.express) expLayout else null
            val chipW = exp?.let { it.size.width + pad } ?: 0f
            rotate(sign.placed.angleDeg, sign.placed.centre) {
                scale(k, sign.placed.centre) {
                    val box = Rect(
                        sign.placed.centre - Offset(sign.plate.width / 2, sign.plate.height / 2),
                        sign.plate
                    )
                    val path = TerminalSign.outline(box, sign.placed.right, tip)
                    drawPath(
                        path,
                        Color.White,
                        style = Stroke(width = outline * 2, join = StrokeJoin.Round)
                    )
                    drawPath(path, color)
                    var x = if (sign.placed.right) box.left + pad else box.left + tip + pad
                    if (exp != null) {
                        drawExpChip(
                            exp,
                            Offset(x, box.top + pad / 2),
                            chipW,
                            time.size.height.toFloat()
                        )
                        x += chipW + pad / 2
                    }
                    drawText(time, topLeft = Offset(x, box.top + pad / 2))
                }
            }
        }
    }
}

/** One countdown sign whose place stays until the window, the next train or the plate width changes. */
private class ClockSign(
    val departS: Int,
    val express: Boolean,
    val color: Color,
    val plate: Size,
    val placed: TerminalSign.Placed,
)

/** Collision against names, other signs and tracks: done when the recording changes, not every tick. */
private fun placeClocks(
    next: List<TerminalDepartures.Next>,
    nowS: Int,
    network: MetroNetwork,
    geometry: MapGeometry,
    scale: Float,
    offset: Offset,
    clip: Rect,
    nameGrid: LabelGrid,
    gpsPoint: Offset?,
    endsAlone: Set<Pair<String, Int>>,
    tracks: List<MapGeometry.Track>,
    placements: Map<Int, SignPlacement>,
    measurer: TextMeasurer,
    expLayout: TextLayoutResult,
    density: Density,
): List<ClockSign> {
    val k = with(density) { (scale / (COMFORT_NAME_HEIGHT.toPx() / WORLD_NAME_HEIGHT)).coerceAtMost(1.4f) }
    val pad = with(density) { 5.dp.toPx() }
    val tip = with(density) { 7.dp.toPx() }
    val gap = with(density) { 7.dp.toPx() }
    fun world(box: Rect) = Rect((box.topLeft - offset) / scale, (box.bottomRight - offset) / scale)
    val viewClip = if (clip.width > 0f && clip.height > 0f) clip else Rect.Zero
    val taken = LabelGrid()
    val stacked = HashMap<Int, Int>()
    val ready = ArrayList<ClockSign>()
    val canvas = if (viewClip.width > 0f) viewClip else Rect(-150f, -150f, 2_000f, 4_000f)
    for (clock in next) {
        val p = geometry.points[clock.stationId] ?: continue
        val c = p * scale + offset
        if (c.x < canvas.left - 150 || c.y < canvas.top - 150 || c.x > canvas.right + 150 || c.y > canvas.bottom + 150) continue
        val leaving = geometry.pointBetween(
            clock.lineId, clock.stationId, clock.towardStationId, 0.0
        )?.direction ?: Offset.Zero
        val color = network.lineById[clock.lineId]?.color?.let { Color(it.toInt()) } ?: Color.DarkGray
        val time = measurer.measure(
            persianDigits(TerminalDepartures.format(clock.departS - nowS)),
            TextStyle(
                fontFamily = Vazirmatn,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = lineInk(color)
            )
        )
        val exp = clock.express
        val chipW = if (exp) expLayout.size.width + pad else 0f
        val contentW = time.size.width + (if (exp) chipW + pad / 2 else 0f)
        val plate = Size(contentW + 2 * pad + tip, time.size.height + pad)
        val rule = placements[clock.stationId]
        val stack = stacked[clock.stationId] ?: 0
        val beyondEnd = (clock.lineId to clock.stationId) in endsAlone
        val options = TerminalSign.candidates(
            c, leaving, beyondEnd, rule?.mode, plate * k, gap * k,
            nudge = with(density) { (rule?.nudgeDownDp ?: 0f).dp.toPx() * k },
            stack = stack,
            shiftRight = with(density) { (rule?.nudgeRightDp ?: 0f).dp.toPx() * k },
        )
        val clearOfSigns = options.filter { o -> !taken.hits(o.bounds) }
        val gpsBox = gpsPoint?.let { g ->
            val gc = g * scale + offset
            val r = with(density) { (MARKER_DOT + HALO_GROW).toPx() }
            Rect(gc.x - r, gc.y - r, gc.x + r, gc.y + r)
        }
        val clearOfNames = clearOfSigns.filter { o ->
            !nameGrid.hits(o.bounds) && (gpsBox == null || !gpsBox.overlaps(o.bounds))
        }
        val chosen = clearOfNames.firstOrNull { o -> !onTrack(world(o.bounds), tracks) }
            ?: clearOfNames.firstOrNull() ?: clearOfSigns.firstOrNull() ?: continue
        val fitClip = if (viewClip.width > 0f) viewClip else chosen.bounds
        val fittedBounds = LabelScreenFit.fittedBox(chosen.bounds, fitClip, c)
        val placed = chosen.copy(
            centre = chosen.centre + Offset(
                fittedBounds.center.x - chosen.bounds.center.x,
                fittedBounds.center.y - chosen.bounds.center.y,
            )
        )
        taken.add(placed.bounds)
        stacked[clock.stationId] = stack + 1
        ready += ClockSign(clock.departS, clock.express, color, plate, placed)
    }
    return ready
}

/** Skip whole tracks before testing their individual bends. */
private fun onTrack(box: Rect, tracks: List<MapGeometry.Track>): Boolean {
    for (track in tracks) {
        if (!box.intersectsTrack(track.bounds)) continue
        val line = track.points
        for (i in 1 until line.size) {
            if (TerminalSign.crosses(line[i - 1], line[i], box)) return true
        }
    }
    return false
}

/** "EXP" in red on a small white plate, before an express train's time (red on the line's colour would not read). */
private fun DrawScope.drawExpChip(
    layout: TextLayoutResult,
    at: Offset,
    width: Float,
    height: Float
) {
    drawRoundRect(Color.White, at, Size(width, height), CornerRadius(height / 4))
    drawText(
        layout,
        topLeft = Offset(
            at.x + (width - layout.size.width) / 2,
            at.y + (height - layout.size.height) / 2
        )
    )
}

private val EXP_RED = Color(0xFFE53935)
