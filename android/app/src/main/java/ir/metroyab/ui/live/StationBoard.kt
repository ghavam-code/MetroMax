package ir.metroyab.ui.live

import ir.metroyab.ui.theme.BoardAccent
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.DirectionsBus
import ir.metroyab.engine.PositionSource
import ir.metroyab.model.TransitMode
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.metroyab.R
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.MotionState
import ir.metroyab.tracking.TrackingState
import ir.metroyab.ui.components.LineBadges
import ir.metroyab.ui.format.percent
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.BoardInkSoft
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import ir.metroyab.ui.theme.StopRed
import ir.metroyab.ui.theme.lineColor

/**
 * The station sign: where you are, in large type on a dark board (as in the stations),
 * with the line's colour as a stripe, the previous and next stops, and the live status.
 * It also holds the start / stop button, so the main action is always in the same place.
 */
@Composable
fun StationBoard(state: TrackingState, network: MetroNetwork, onStart: () -> Unit, onStop: () -> Unit) {
    val estimate = state.estimate
    val station = estimate.stationId?.let { network.stationById[it] }
    val lines = station?.let { network.linesOf(it.id) }.orEmpty()
    // At an interchange the colour of the line we are on (its platform), not just the first line.
    val line = lines.firstOrNull { it.id == estimate.lineId } ?: lines.firstOrNull()
    val stripe = line?.let { lineColor(it.color) } ?: MetroYellow

    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(BoardBg),
    ) {
        Box(Modifier.fillMaxWidth().height(8.dp).background(stripe))
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.current_station), style = MaterialTheme.typography.labelLarge,
                    color = OnBoardMuted, modifier = Modifier.weight(1f))
                if (lines.isNotEmpty()) LineBadges(lines, 26)
                if (state.running) {
                    // Red in every theme: stopping must never be mistaken for anything else.
                    Button(
                        onClick = onStop,
                        colors = ButtonDefaults.buttonColors(containerColor = StopRed, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.padding(start = 8.dp).height(36.dp),
                    ) {
                        Icon(Icons.Default.Stop, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.stop_tracking_short))
                    }
                }
            }
            // Metro or BRT, and what placed us - only once the data has a BRT at all.
            if (state.running && network.lines.any { it.mode == TransitMode.BRT }) TransitLine(state)
            Spacer(Modifier.height(4.dp))
            Text(
                text = when {
                    !state.running -> stringResource(R.string.tracking_off)
                    station != null -> station.nameFa
                    else -> stringResource(R.string.live_searching)
                },
                style = MaterialTheme.typography.headlineLarge,
                color = if (station != null) OnBoard else OnBoardMuted,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start,
            )
            station?.nameEn?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = OnBoardMuted, maxLines = 1)
            }

            if (!state.running) {
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = BoardInk),
                ) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.start_tracking), style = MaterialTheme.typography.titleMedium)
                }
                return@Column
            }

            val previous = estimate.previousStationId?.let { network.stationById[it] }
            val next = estimate.nextStationId?.let { network.stationById[it] }
            if (previous != null || next != null) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StopLabel(stringResource(R.string.previous_station), previous?.nameFa, Modifier.weight(1f), TextAlign.Start)
                    // Points the way of travel (mirrored for right-to-left).
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = stripe, modifier = Modifier.padding(horizontal = 8.dp))
                    StopLabel(stringResource(R.string.next_station), next?.nameFa, Modifier.weight(1f), TextAlign.End)
                }
            }

            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(BoardInkSoft)) {
                Box(Modifier.fillMaxWidth(estimate.probability.toFloat().coerceIn(0f, 1f)).height(4.dp).background(MetroYellow))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val (trainText, trainColor) = when (estimate.motion) {
                    MotionState.STILL -> R.string.motion_train_still to Color(0xFF66BB6A)
                    MotionState.MOVING -> R.string.motion_train_moving to MetroYellow
                    MotionState.UNKNOWN -> R.string.motion_train_unknown to OnBoardMuted
                }
                // Standing/moving means the train: only once a station is known (not on the street).
                if (station != null) {
                    StatusPill(stringResource(trainText), dot = trainColor)
                    StatusPill(stringResource(R.string.confidence, percent(estimate.probability)))
                }
                if (state.walk.walking) StatusPill(stringResource(R.string.walk_walking), icon = Icons.AutoMirrored.Filled.DirectionsWalk)
            }

            if (station == null && estimate.candidates.isNotEmpty() && estimate.candidates[0].probability > 0.05) {
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.candidates) + " " + estimate.candidates.mapNotNull { c ->
                        network.stationById[c.stationId]?.let { "${it.nameFa} ${percent(c.probability)}" }
                    }.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall, color = OnBoardMuted,
                )
            }
        }
    }
}

@Composable
private fun StopLabel(label: String, name: String?, modifier: Modifier, align: TextAlign) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = OnBoardMuted, textAlign = align, modifier = Modifier.fillMaxWidth())
        Text(name ?: "—", style = MaterialTheme.typography.titleMedium, color = OnBoard, textAlign = align,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun StatusPill(text: String, dot: Color? = null, icon: ImageVector? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(BoardInkSoft).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Spacer(Modifier.width(6.dp))
        }
        if (icon != null) {
            Icon(icon, null, tint = OnBoard, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = OnBoard)
    }
}

/** "Metro" or "BRT · position from GPS / the cells", with the matching icon. */
@Composable
private fun TransitLine(state: TrackingState) {
    val brt = state.transit == TransitMode.BRT
    val source = when {
        !brt -> null
        state.estimate.source == PositionSource.GPS -> stringResource(R.string.source_gps)
        state.gpsOn && state.gps == null -> stringResource(R.string.gps_searching)
        else -> stringResource(R.string.source_cells)
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Icon(if (brt) Icons.Default.DirectionsBus else Icons.Default.DirectionsSubway, null,
            tint = BoardAccent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            listOfNotNull(stringResource(if (brt) R.string.transit_brt else R.string.transit_metro), source).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium, color = OnBoardMuted,
        )
    }
}
