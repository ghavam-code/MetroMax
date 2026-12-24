package ir.metromax.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.model.MetroNetwork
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
    offsetNow: () -> Offset,
    /** Keep the countdown off the GPS dot so the time stays readable. */
    gpsPoint: Offset? = null,
    /**
     * Visible map rectangle in this canvas's pixels. Read while drawing: a pan does not
     * recompose this layer, so a clip captured at composition would keep the old window
     * and leave a terminus sign cut by the edge.
     */
    visibleClip: () -> Rect = { Rect.Zero },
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

    Canvas(Modifier
        .fillMaxSize()
        .graphicsLayer {}) {
        val o0 = offsetNow()
        val k = mapScaleFactor(scale)
        val pad = 5.dp.toPx()
        val tip = 7.dp.toPx()
        val gap = 7.dp.toPx()
        val outline = 1.5.dp.toPx()

        // A clock tick changes only the text. Keep collision checks in world space.
        fun world(box: Rect) = Rect((box.topLeft - o0) / scale, (box.bottomRight - o0) / scale)
        val clip = visibleClip()
        val viewClip = if (clip.width > 0f && clip.height > 0f) clip else Rect(0f, 0f, size.width, size.height)
        val nameBoxes = labels?.placements?.mapNotNull { (id, placement) ->
            val point = geometry.points[id] ?: return@mapNotNull null
            val ratio = labels.ratio(id, scale)
            val origin = placement.anchoredOrigin(point, ratio) * scale + o0
            val station = point * scale + o0
            val labelScale = scale * ratio
            val fitted = LabelScreenFit.fittedOrigin(
                origin, placement.rotationDeg, placement.plate, labelScale, viewClip, station
            )
            LabelScreenFit.bounds(fitted, placement.rotationDeg, placement.plate, labelScale)
        }.orEmpty()
        val taken = ArrayList<Rect>()
        val stacked = HashMap<Int, Int>()
        for (clock in next) {
            val p = geometry.points[clock.stationId] ?: continue
            val c = p * scale + o0
            if (c.x < -150 || c.y < -150 || c.x > size.width + 150 || c.y > size.height + 150) continue
            val leaving = geometry.pointBetween(
                clock.lineId,
                clock.stationId,
                clock.towardStationId,
                0.0
            )?.direction ?: Offset.Zero
            val color =
                network.lineById[clock.lineId]?.color?.let { Color(it.toInt()) } ?: Color.DarkGray
            val time = measurer.measure(
                persianDigits(TerminalDepartures.format(clock.departS - nowS)),
                TextStyle(
                    fontFamily = Vazirmatn,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = lineInk(color)
                )
            )
            val exp = if (clock.express) expLayout else null
            val chipW = exp?.let { it.size.width + pad } ?: 0f
            val contentW = time.size.width + (exp?.let { chipW + pad / 2 } ?: 0f)
            // The plate at full size; placed (and its box tested) at the map's scale.
            val plate = Size(contentW + 2 * pad + tip, time.size.height + pad)
            val rule = placements[clock.stationId]
            val stack = stacked[clock.stationId] ?: 0
            val beyondEnd = (clock.lineId to clock.stationId) in endsAlone
            val options = TerminalSign.candidates(
                c,
                leaving,
                beyondEnd,
                rule?.mode,
                plate * k,
                gap * k,
                nudge = (rule?.nudgeDownDp ?: 0f).dp.toPx() * k,
                stack = stack,
                shiftRight = (rule?.nudgeRightDp ?: 0f).dp.toPx() * k
            )
            val clearOfSigns = options.filter { o -> taken.none { it.overlaps(o.bounds) } }
            val gpsBox = gpsPoint?.let { g ->
                val c = g * scale + o0
                val r = (MARKER_DOT + HALO_GROW).toPx()
                Rect(c.x - r, c.y - r, c.x + r, c.y + r)
            }
            val clearOfNames = clearOfSigns.filter { o ->
                nameBoxes.none { it.overlaps(o.bounds) } && (gpsBox == null || !gpsBox.overlaps(o.bounds))
            }
            val chosen = clearOfNames.firstOrNull { o -> !onTrack(world(o.bounds), tracks) }
                ?: clearOfNames.firstOrNull() ?: clearOfSigns.firstOrNull() ?: continue
            val fittedBounds = LabelScreenFit.fittedBox(chosen.bounds, viewClip, c)
            val placed = chosen.copy(
                centre = chosen.centre + Offset(
                    fittedBounds.center.x - chosen.bounds.center.x,
                    fittedBounds.center.y - chosen.bounds.center.y,
                )
            )
            taken += placed.bounds
            stacked[clock.stationId] = stack + 1
            rotate(placed.angleDeg, placed.centre) {
                scale(k, placed.centre) {
                    val box = Rect(placed.centre - Offset(plate.width / 2, plate.height / 2), plate)
                    val path = TerminalSign.outline(box, placed.right, tip)
                    drawPath(
                        path,
                        Color.White,
                        style = Stroke(width = outline * 2, join = StrokeJoin.Round)
                    )
                    drawPath(path, color)
                    var x = if (placed.right) box.left + pad else box.left + tip + pad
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
