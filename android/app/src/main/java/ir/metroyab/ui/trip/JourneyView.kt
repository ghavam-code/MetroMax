package ir.metroyab.ui.trip

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ir.metroyab.R
import ir.metroyab.model.Line
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.PlannedStop
import ir.metroyab.schedule.JourneyEta
import ir.metroyab.schedule.TehranClock
import ir.metroyab.ui.components.LineBadge
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardInkSoft
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import ir.metroyab.ui.theme.lineColor

/** One ride on one line: [stops] starts at the boarding station. */
data class JourneyLeg(val line: Line, val stops: List<PlannedStop>, val towardsId: Int?, val departS: Int, val arriveS: Int) {
    val board: Int get() = stops.first().stationId
    val alight: Int get() = stops.last().stationId
}

/** The plan cut into legs with expected times: from the timetable when known, else typical hops. */
data class JourneyTimes(val legs: List<JourneyLeg>, val nowS: Int) {
    val arriveS: Int get() = legs.lastOrNull()?.arriveS ?: nowS
    val minutesLeft: Int get() = ((arriveS - nowS + 59) / 60).coerceAtLeast(0)
    val stops: Int get() = legs.sumOf { it.stops.size - 1 }
    val transfers: Int get() = (legs.size - 1).coerceAtLeast(0)

    /** Expected time at [index] of a leg's stops (straight line between its depart and arrive). */
    fun timeAt(leg: JourneyLeg, index: Int): Int =
        if (leg.stops.size <= 1) leg.departS else leg.departS + (leg.arriveS - leg.departS) * index / (leg.stops.size - 1)

    companion object {
        /** Measured on the rides: about 2 min 15 s from station to station, stops included. */
        const val HOP_S = 135
        /** Walking between platforms, and an average wait for the next train. */
        const val TRANSFER_WALK_S = 180
        const val TYPICAL_WAIT_S = 180

        fun of(network: MetroNetwork, plan: List<PlannedStop>, eta: JourneyEta?, nowS: Int): JourneyTimes {
            val legs = mutableListOf<JourneyLeg>()
            var start = 0
            var t = nowS
            var legIndex = 0
            for (i in 1..plan.lastIndex) {
                val line = plan[i].lineId ?: continue
                val endHere = i == plan.lastIndex || plan[i + 1].lineId != line
                if (!endHere) continue
                val stops = plan.subList(start, i + 1)
                val l = network.lineById[line] ?: continue
                val route = network.routes.firstOrNull { r ->
                    r.lineId == line && r.stationIds.indexOf(stops.first().stationId).let { a -> a >= 0 && r.stationIds.indexOf(stops.last().stationId) > a }
                }
                val sched = eta?.legs?.getOrNull(legIndex)
                if (legIndex > 0) t += TRANSFER_WALK_S
                val depart = sched?.departS ?: if (legIndex > 0) t + TYPICAL_WAIT_S else t
                val arrive = sched?.arriveS?.takeIf { it >= depart } ?: (depart + (stops.size - 1) * HOP_S)
                legs += JourneyLeg(l, stops, route?.stopIds?.lastOrNull(), maxOf(depart, nowS), maxOf(arrive, nowS))
                t = maxOf(arrive, nowS)
                start = i
                legIndex++
            }
            return JourneyTimes(legs, nowS)
        }
    }
}

private fun hhmm(s: Int) = persianDigits(TehranClock.hhmm(s))

/** The journey card: time left, arrival time, stops, transfers and a line-coloured progress bar. */
@Composable
fun JourneyHero(times: JourneyTimes, network: MetroNetwork, destinationId: Int, totalStops: Int?, stopsLeft: Int?, modifier: Modifier = Modifier) {
    val dest = network.stationById[destinationId]?.nameFa.orEmpty()
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(BoardBg).padding(18.dp)) {
        Text(stringResource(R.string.jv_to, dest), style = MaterialTheme.typography.titleMedium, color = OnBoardMuted)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(persianDigits(times.minutesLeft), style = MaterialTheme.typography.displayMedium, color = BoardAccent, fontWeight = FontWeight.Black)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.jv_minutes), style = MaterialTheme.typography.titleLarge, color = OnBoard, modifier = Modifier.padding(bottom = 8.dp))
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 6.dp)) {
                Text(stringResource(R.string.jv_arrive_label), style = MaterialTheme.typography.labelMedium, color = OnBoardMuted)
                Text(stringResource(R.string.jv_around, hhmm(times.arriveS)), style = MaterialTheme.typography.titleLarge, color = OnBoard)
            }
        }
        Spacer(Modifier.height(10.dp))
        // One segment per leg in its line colour; the part already ridden is bright.
        val total = (totalStops ?: times.stops).coerceAtLeast(1)
        val done = (total - (stopsLeft ?: times.stops)).coerceIn(0, total)
        Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)) {
            if (done > 0) Box(Modifier.weight(done.toFloat()).fillMaxHeight().background(Color(0xFF5A5A5A)))
            times.legs.forEachIndexed { i, leg ->
                if (i > 0) Spacer(Modifier.width(3.dp))
                Box(Modifier.weight((leg.stops.size - 1).coerceAtLeast(1).toFloat()).fillMaxHeight().background(lineColor(leg.line.color)))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(stringResource(R.string.jv_stops, persianDigits(stopsLeft ?: times.stops)))
            Pill(if (times.transfers == 0) stringResource(R.string.jv_no_transfer) else stringResource(R.string.jv_transfers, persianDigits(times.transfers)))
            times.legs.forEach { LineBadge(it.line, 24) }
        }
    }
}

@Composable
private fun Pill(text: String) {
    Text(text, color = OnBoard, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(BoardInkSoft).padding(horizontal = 10.dp, vertical = 5.dp))
}

/** "خط ۳ به سمت آزادگان" in the line's colour, a size larger: the part to look for on the signs. */
@Composable
private fun lineAndDirection(line: Line, towards: String?) = buildAnnotatedString {
    withStyle(SpanStyle(color = lineColor(line.color), fontWeight = FontWeight.Black, fontSize = MaterialTheme.typography.titleLarge.fontSize)) {
        append(line.nameFa)
        towards?.let { append(" " + stringResource(R.string.jv_towards, it)) }
    }
}

/**
 * The route, leg by leg: where to board and in which direction, each station with its
 * expected time, and at every line change exactly what to do. [currentId] is where we are.
 */
@Composable
fun JourneyTimeline(times: JourneyTimes, network: MetroNetwork, currentId: Int?, walking: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        times.legs.forEachIndexed { i, leg ->
            if (i > 0) TransferCard(times.legs[i - 1], leg, network, here = currentId == leg.board, walking = walking)
            LegCard(leg, times, network, currentId, first = i == 0)
        }
        val last = times.legs.lastOrNull() ?: return@Column
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Flag, null, tint = Color(0xFF43A047), modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.jv_destination, network.stationById[last.alight]?.nameFa.orEmpty()), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.jv_get_off_there), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(hhmm(last.arriveS), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun LegCard(leg: JourneyLeg, times: JourneyTimes, network: MetroNetwork, currentId: Int?, first: Boolean) {
    val color = lineColor(leg.line.color)
    val towards = leg.towardsId?.let { network.stationById[it]?.nameFa }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f))) {
        Column {
            Box(Modifier.fillMaxWidth().height(6.dp).background(color))
            Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                LineBadge(leg.line, 34)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    val boardText = stringResource(if (first) R.string.jv_board else R.string.jv_board_next)
                    val coloured = lineAndDirection(leg.line, towards)
                    Text(buildAnnotatedString { append("$boardText "); append(coloured) }, style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.jv_leg_info, persianDigits(leg.stops.size - 1), persianDigits(((leg.arriveS - leg.departS + 59) / 60).coerceAtLeast(1))),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(hhmm(leg.departS), style = MaterialTheme.typography.titleMedium, color = color)
            }
            Spacer(Modifier.height(6.dp))
            // Every station of the leg.
            val n = leg.stops.size
            leg.stops.forEachIndexed { idx, stop ->
                run {
                    val kind = when {
                        stop.stationId == currentId -> RowKind.HERE
                        idx == 0 || idx == n - 1 -> RowKind.END
                        !network.isStop(stop.lineId, stop.stationId) -> RowKind.PASS
                        else -> RowKind.STOP
                    }
                    StationRow(stop.stationId, network.stationById[stop.stationId]?.nameFa.orEmpty(), times.timeAt(leg, idx), color, kind,
                        top = idx > 0, bottom = idx < n - 1)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private enum class RowKind { HERE, END, STOP, PASS, MORE }

/** One station on the leg's rail: dot (pulsing where we are), name, expected time. */
@Composable
private fun StationRow(
    id: Int?, name: String, timeS: Int?, color: Color, kind: RowKind, modifier: Modifier = Modifier,
    top: Boolean = true, bottom: Boolean = true,
) {
    val pulse = if (kind == RowKind.HERE) {
        rememberInfiniteTransition(label = "here").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "p").value
    } else 0f
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(28.dp).fillMaxHeight()) {
            val x = size.width / 2
            val w = 5.dp.toPx()
            if (top) drawLine(color, Offset(x, 0f), Offset(x, size.height / 2), w)
            if (bottom) drawLine(color, Offset(x, size.height / 2), Offset(x, size.height), w)
            val c = Offset(x, size.height / 2)
            when (kind) {
                RowKind.HERE -> {
                    drawCircle(MetroYellow.copy(alpha = 0.4f * (1 - pulse)), 9.dp.toPx() + 8.dp.toPx() * pulse, c)
                    drawCircle(MetroYellow, 8.dp.toPx(), c)
                    drawCircle(Color.Black, 3.dp.toPx(), c)
                }
                RowKind.END -> { drawCircle(Color.White, 7.dp.toPx(), c); drawCircle(color, 7.dp.toPx(), c, style = Stroke(3.dp.toPx())) }
                RowKind.STOP -> drawCircle(Color.White, 4.dp.toPx(), c)
                RowKind.PASS -> drawCircle(Color.Gray, 3.dp.toPx(), c)
                RowKind.MORE -> { for (k in -1..1) drawCircle(color, 2.dp.toPx(), Offset(x, c.y + k * 6.dp.toPx())) }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).padding(vertical = 7.dp)) {
            Text(
                name,
                style = when (kind) {
                    RowKind.HERE, RowKind.END -> MaterialTheme.typography.titleMedium
                    RowKind.MORE -> MaterialTheme.typography.labelLarge
                    else -> MaterialTheme.typography.bodyLarge
                },
                color = when (kind) {
                    RowKind.HERE -> MaterialTheme.colorScheme.primary
                    RowKind.PASS, RowKind.MORE -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            if (kind == RowKind.HERE) Text(stringResource(R.string.jv_you_are_here), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            if (kind == RowKind.PASS) Text(stringResource(R.string.trip_passing), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        timeS?.let { Text(hhmm(it), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/**
 * The line change, spelled out: get off here and go to that line, towards its terminus
 * (the phrase in the line's colour, as on the signs). The thick frame alternates the two
 * lines' colours, the new line's dashes twice as long as the old one's.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferCard(from: JourneyLeg, to: JourneyLeg, network: MetroNetwork, here: Boolean, walking: Boolean) {
    val station = network.stationById[to.board]?.nameFa.orEmpty()
    val towards = to.towardsId?.let { network.stationById[it]?.nameFa }
    val fromColor = lineColor(from.line.color)
    val toColor = lineColor(to.line.color)
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.fillMaxWidth()
            .drawBehind {
                val w = 6.dp.toPx()
                val unit = 12.dp.toPx()
                val outline = Path().apply {
                    addRoundRect(RoundRect(w / 2, w / 2, size.width - w / 2, size.height - w / 2, CornerRadius(18.dp.toPx())))
                }
                // Next line underneath, the old line's dashes (half as long) on top.
                drawPath(outline, toColor, style = Stroke(w))
                drawPath(outline, fromColor, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(unit, 2 * unit))))
            }
            .padding(6.dp)
            .clip(shape)
            .background(if (here) toColor.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LineBadge(from.line, 26)
                Icon(Icons.Default.SwapHoriz, null, tint = toColor, modifier = Modifier.padding(horizontal = 6.dp).size(26.dp))
                LineBadge(to.line, 26)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(if (here) R.string.jv_transfer_now else R.string.jv_transfer_title),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(stringResource(R.string.jv_transfer_get_off, station), style = MaterialTheme.typography.titleMedium)
            // "go to [line 3 towards Azadegan]": the phrase white on one block of the line's colour.
            FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.jv_transfer_go) + " ", style = MaterialTheme.typography.titleMedium)
                Text(
                    to.line.nameFa + (towards?.let { " " + stringResource(R.string.jv_towards, it) } ?: ""),
                    color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(toColor).padding(horizontal = 10.dp, vertical = 2.dp),
                )
                Text(" " + stringResource(R.string.jv_transfer_tail), style = MaterialTheme.typography.titleMedium)
            }
            if (here && walking) {
                Text(stringResource(R.string.walk_transfer, to.line.nameFa), style = MaterialTheme.typography.bodySmall, color = toColor)
            }
        }
    }
}

/**
 * The whole route in one line of icons, for a glance before boarding:
 * board at A (towards X) -- change at B (towards Y) -- get off at C.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JourneySummary(times: JourneyTimes, network: MetroNetwork) {
    if (times.legs.isEmpty()) return
    fun name(id: Int?) = id?.let { network.stationById[it]?.nameFa }.orEmpty()
    Card(colors = CardDefaults.cardColors(containerColor = BoardBg)) {
        FlowRow(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            times.legs.forEachIndexed { i, leg ->
                val color = lineColor(leg.line.color)
                SummaryChip(
                    if (i == 0) Icons.Default.Train else Icons.Default.SwapHoriz, color,
                    name(leg.board),
                    if (i == 0) stringResource(R.string.jv_sum_towards, name(leg.towardsId))
                    else stringResource(R.string.jv_sum_change, name(leg.towardsId)),
                )
                Box(Modifier.width(22.dp).height(4.dp).background(color, CircleShape))
            }
            val last = times.legs.last()
            SummaryChip(Icons.Default.Flag, Color(0xFF43A047), name(last.alight), stringResource(R.string.jv_sum_get_off))
        }
    }
}

/** Switches between the detailed route and the one-line summary (each replaces the other). */
@Composable
fun RouteModeButton(summary: Boolean, onToggle: () -> Unit) {
    OutlinedButton(onClick = onToggle, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Route, null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (summary) R.string.jv_details else R.string.jv_summary))
    }
}

@Composable
private fun SummaryChip(icon: ImageVector, color: Color, station: String, note: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.22f)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(station, color = OnBoard, style = MaterialTheme.typography.labelLarge)
        Text(" ($note)", color = OnBoardMuted, style = MaterialTheme.typography.labelMedium)
    }
}
