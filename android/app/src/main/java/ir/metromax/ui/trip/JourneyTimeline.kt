package ir.metromax.ui.trip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.components.LineBadge
import ir.metromax.ui.components.rememberPulse
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

/**
 * The route, leg by leg: where to board and in which direction, each station with its
 * expected time, and at every line change exactly what to do. [currentId] is where we are.
 */
@Composable
fun JourneyTimeline(
    times: JourneyTimes, network: MetroNetwork, currentId: Int?,
    walking: Boolean = false, tracking: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        times.legs.forEachIndexed { i, leg ->
            if (i > 0) TransferCard(
                times.legs[i - 1],
                leg,
                network,
                here = currentId == times.legs[i - 1].alight || currentId == leg.board,
                walking = walking
            )
            LegCard(leg, times, network, currentId, first = i == 0)
        }
        val last = times.legs.lastOrNull() ?: return@Column
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Flag,
                    null,
                    tint = Color(0xFF43A047),
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(
                            R.string.jv_destination,
                            bidiIsolate(network.stationById[last.alight]?.shown().orEmpty())
                        ), style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        stringResource(if (tracking) R.string.jv_get_off_there else R.string.jv_get_off_offline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(hhmm(last.arriveS), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun LegCard(
    leg: JourneyLeg,
    times: JourneyTimes,
    network: MetroNetwork,
    currentId: Int?,
    first: Boolean
) {
    val color = lineColor(leg.line.color)
    val towards = leg.towardsId?.let { bidiIsolate(network.stationById[it]?.shown().orEmpty()) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f))
    ) {
        Column {
            Box(Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(color))
            Row(
                Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LineBadge(leg.line, 34)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    val boardText =
                        stringResource(if (first) R.string.jv_board else R.string.jv_board_next)
                    val coloured = lineAndDirection(leg.line, towards)
                    Text(
                        buildAnnotatedString { append("$boardText "); append(coloured) },
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        pluralStringResource(
                            R.plurals.jv_leg_info,
                            (leg.stops.size - 1).coerceAtLeast(0),
                            persianDigits(leg.stops.size - 1),
                            persianDigits(((leg.arriveS - leg.departS + 59) / 60).coerceAtLeast(1))
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                    StationRow(
                        stop.stationId,
                        network.stationById[stop.stationId]?.shown().orEmpty(),
                        times.timeAt(leg, idx),
                        color,
                        kind,
                        top = idx > 0,
                        bottom = idx < n - 1
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

internal enum class RowKind { HERE, END, STOP, PASS, MORE }

/** One station on the leg's rail: dot (pulsing where we are), name, expected time. */
@Composable
internal fun StationRow(
    id: Int?, name: String, timeS: Int?, color: Color, kind: RowKind, modifier: Modifier = Modifier,
    top: Boolean = true, bottom: Boolean = true, passed: Boolean = false,
) {
    // Read only while drawing: the pulse redraws this small dot, it never recomposes the row.
    val pulseState = rememberPulse(kind == RowKind.HERE, periodMs = 1_400)
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier
            .width(28.dp)
            .fillMaxHeight()) {
            val x = size.width / 2
            val w = 5.dp.toPx()
            if (top) drawLine(color, Offset(x, 0f), Offset(x, size.height / 2), w)
            if (bottom) drawLine(color, Offset(x, size.height / 2), Offset(x, size.height), w)
            val c = Offset(x, size.height / 2)
            when (kind) {
                RowKind.HERE -> {
                    val pulse = pulseState.value
                    drawCircle(
                        MetroYellow.copy(alpha = 0.4f * (1 - pulse)),
                        9.dp.toPx() + 8.dp.toPx() * pulse,
                        c
                    )
                    drawCircle(MetroYellow, 8.dp.toPx(), c)
                    drawCircle(Color.Black, 3.dp.toPx(), c)
                }

                RowKind.END -> {
                    drawCircle(Color.White, 7.dp.toPx(), c); drawCircle(
                        color,
                        7.dp.toPx(),
                        c,
                        style = Stroke(3.dp.toPx())
                    )
                }

                RowKind.STOP -> drawCircle(Color.White, 4.dp.toPx(), c)
                RowKind.PASS -> drawCircle(Color.Gray, 3.dp.toPx(), c)
                RowKind.MORE -> {
                    for (k in -1..1) drawCircle(
                        color,
                        2.dp.toPx(),
                        Offset(x, c.y + k * 6.dp.toPx())
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier
            .weight(1f)
            .padding(vertical = 7.dp)) {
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
            if (passed) Text(stringResource(R.string.trip_stop_passed), style = MaterialTheme.typography.labelSmall)
            if (kind == RowKind.HERE) Text(stringResource(R.string.jv_you_are_here), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            if (kind == RowKind.PASS) Text(stringResource(R.string.trip_passing), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * The line change, spelled out: get off here and go to that line, towards its terminus
 * (the phrase in the line's colour, as on the signs). The thick frame alternates the two
 * lines' colours, the new line's dashes twice as long as the old one's.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferCard(
    from: JourneyLeg,
    to: JourneyLeg,
    network: MetroNetwork,
    here: Boolean,
    walking: Boolean
) {
    // Get off at this ride's last stop. A walk to another station (BRT to metro) must not name the next boarding stop.
    val (getOff, walkId) = transferStops(from, to)
    val station = bidiIsolate(network.stationById[getOff]?.shown().orEmpty())
    val walkTo = walkId?.let { network.stationById[it]?.shown() }?.let(::bidiIsolate)
    val towards = to.towardsId?.let { bidiIsolate(network.stationById[it]?.shown().orEmpty()) }
    val fromColor = lineColor(from.line.color)
    val toColor = lineColor(to.line.color)
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val w = 6.dp.toPx()
                val unit = 12.dp.toPx()
                val outline = Path().apply {
                    addRoundRect(
                        RoundRect(
                            w / 2,
                            w / 2,
                            size.width - w / 2,
                            size.height - w / 2,
                            CornerRadius(18.dp.toPx())
                        )
                    )
                }
                // Next line underneath, the old line's dashes (half as long) on top.
                drawPath(outline, toColor, style = Stroke(w))
                drawPath(
                    outline,
                    fromColor,
                    style = Stroke(
                        w,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(unit, 2 * unit))
                    )
                )
            }
            .padding(6.dp)
            .clip(shape)
            .background(if (here) toColor.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LineBadge(from.line, 26)
                Icon(
                    Icons.Default.SwapHoriz,
                    null,
                    tint = toColor,
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .size(26.dp)
                )
                LineBadge(to.line, 26)
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(if (here) R.string.jv_transfer_now else R.string.jv_transfer_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                stringResource(R.string.jv_transfer_get_off, station),
                style = MaterialTheme.typography.titleMedium
            )
            walkTo?.let {
                Text(
                    stringResource(R.string.jv_transfer_walk, it),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            // "go to [line 3 towards Azadegan]": the phrase white on one block of the line's colour.
            FlowRow(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.jv_transfer_go) + " ",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    to.line.shown() + (towards?.let { " " + stringResource(R.string.jv_towards, it) }
                        ?: ""),
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(toColor)
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                )
                Text(
                    " " + stringResource(R.string.jv_transfer_tail),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (here && walking) {
                Text(
                    stringResource(R.string.walk_transfer, to.line.shown()),
                    style = MaterialTheme.typography.bodySmall,
                    color = toColor
                )
            }
        }
    }
}
