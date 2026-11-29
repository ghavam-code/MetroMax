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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.model.MetroNetwork
import ir.metromax.schedule.TehranClock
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
    timetable: Timetable, network: MetroNetwork, geometry: MapGeometry, labels: MapLabels?, scale: Float, offsetNow: () -> Offset,
) {
    val now by rememberNow(1_000)
    val nowS = TehranClock.secondOfDay(now)
    val day = TehranClock.dayType(now)
    // Recomputed when a train has left (its clock reached zero) or every minute, not every second.
    val firstDeparture = remember(timetable, day, nowS / 60) { TerminalDepartures.next(timetable, day, nowS) }
    val next = if (firstDeparture.any { it.departS < nowS }) TerminalDepartures.next(timetable, day, nowS) else firstDeparture
    // A station that ends its line alone gets the sign beyond the end; any other beside the line.
    val endsAlone = remember(network) {
        network.routes.mapNotNullTo(HashSet()) { r -> r.stationIds.firstOrNull()?.takeIf { network.linesOf(it).size == 1 }?.let { r.lineId to it } }
    }
    val geographic = !geometry.isSchematic
    // Every name's box on the map (world units): fixed while the names are.
    val nameBoxes = remember(labels, geometry) {
        labels?.placements?.keys?.mapNotNull { id -> labels.worldBox(id, id in geometry.brtStations, geographic) }.orEmpty()
    }
    // The drawn tracks (world units), to keep the signs off them.
    val tracks = remember(geometry) {
        geometry.segments.filter { !it.brt }.map { geometry.polyline(it) }.filter { it.size >= 2 }
    }
    val placements = geometry.plane.city.map.signPlacements
    val measurer = rememberTextMeasurer()
    val expLayout = remember(measurer) { measurer.measure("EXP", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Black, color = EXP_RED)) }

    Canvas(Modifier.fillMaxSize()) {
        val o0 = offsetNow()
        val k = mapScaleFactor(scale)
        val pad = 5.dp.toPx()
        val tip = 7.dp.toPx()
        val gap = 7.dp.toPx()
        val outline = 1.5.dp.toPx()
        val names = nameBoxes.map { Rect(it.topLeft * scale + o0, it.bottomRight * scale + o0) }
            .filter { it.right > -200 && it.bottom > -200 && it.left < size.width + 200 && it.top < size.height + 200 }
        val taken = ArrayList<Rect>()
        val stacked = HashMap<Int, Int>()
        for (clock in next) {
            val p = geometry.points[clock.stationId] ?: continue
            val c = p * scale + o0
            if (c.x < -150 || c.y < -150 || c.x > size.width + 150 || c.y > size.height + 150) continue
            val leaving = geometry.pointBetween(clock.lineId, clock.stationId, clock.towardStationId, 0.0)?.direction ?: Offset.Zero
            val color = network.lineById[clock.lineId]?.color?.let { Color(it.toInt()) } ?: Color.DarkGray
            val time = measurer.measure(persianDigits(TerminalDepartures.format(clock.departS - nowS)),
                TextStyle(fontFamily = Vazirmatn, fontSize = 11.sp, fontWeight = FontWeight.Black, color = lineInk(color)))
            val exp = if (clock.express) expLayout else null
            val chipW = exp?.let { it.size.width + pad } ?: 0f
            val contentW = time.size.width + (exp?.let { chipW + pad / 2 } ?: 0f)
            // The plate at full size; placed (and its box tested) at the map's scale.
            val plate = Size(contentW + 2 * pad + tip, time.size.height + pad)
            val rule = placements[clock.stationId]
            val stack = stacked[clock.stationId] ?: 0
            val beyondEnd = (clock.lineId to clock.stationId) in endsAlone
            val options = TerminalSign.candidates(c, leaving, beyondEnd, rule?.mode, plate * k, gap * k,
                nudge = (rule?.nudgeDownDp ?: 0f).dp.toPx() * k, stack = stack, shiftRight = (rule?.nudgeRightDp ?: 0f).dp.toPx() * k)
            val clearOfSigns = options.filter { o -> taken.none { it.overlaps(o.bounds) } }
            val clearOfNames = clearOfSigns.filter { o -> names.none { it.overlaps(o.bounds) } }
            val placed = clearOfNames.firstOrNull { o -> !onTrack(o.bounds, tracks, scale, o0) }
                ?: clearOfNames.firstOrNull() ?: clearOfSigns.firstOrNull() ?: continue
            taken += placed.bounds
            stacked[clock.stationId] = stack + 1
            rotate(placed.angleDeg, placed.centre) {
                scale(k, placed.centre) {
                    val box = Rect(placed.centre - Offset(plate.width / 2, plate.height / 2), plate)
                    val path = TerminalSign.outline(box, placed.right, tip)
                    drawPath(path, Color.White, style = Stroke(width = outline * 2, join = StrokeJoin.Round))
                    drawPath(path, color)
                    var x = if (placed.right) box.left + pad else box.left + tip + pad
                    if (exp != null) {
                        drawExpChip(exp, Offset(x, box.top + pad / 2), chipW, time.size.height.toFloat())
                        x += chipW + pad / 2
                    }
                    drawText(time, topLeft = Offset(x, box.top + pad / 2))
                }
            }
        }
    }
}

/** Whether a sign's [box] (screen) lies on any drawn track. */
private fun onTrack(box: Rect, tracks: List<List<Offset>>, scale: Float, o0: Offset): Boolean {
    val near = box.inflate(box.width + box.height)
    for (line in tracks) {
        var prev = line[0] * scale + o0
        for (i in 1 until line.size) {
            val next = line[i] * scale + o0
            val outside = (prev.x < near.left && next.x < near.left) || (prev.x > near.right && next.x > near.right) ||
                (prev.y < near.top && next.y < near.top) || (prev.y > near.bottom && next.y > near.bottom)
            if (!outside && TerminalSign.crosses(prev, next, box)) return true
            prev = next
        }
    }
    return false
}

/** "EXP" in red on a small white plate, before an express train's time (red on the line's colour would not read). */
private fun DrawScope.drawExpChip(layout: TextLayoutResult, at: Offset, width: Float, height: Float) {
    drawRoundRect(Color.White, at, Size(width, height), CornerRadius(height / 4))
    drawText(layout, topLeft = Offset(at.x + (width - layout.size.width) / 2, at.y + (height - layout.size.height) / 2))
}

private val EXP_RED = Color(0xFFE53935)
