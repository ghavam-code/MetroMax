package ir.metromax.ui.live

import androidx.compose.foundation.layout.BoxWithConstraints
import ir.metromax.ui.components.withFont
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.util.format.persianDigits
import ir.metromax.ui.theme.BoardAccent
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.DirectionsBus
import ir.metromax.engine.PositionSource
import ir.metromax.model.TransitMode
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Search
import ir.metromax.ui.components.StationSearchDialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import ir.metromax.ui.components.LineBadges
import ir.metromax.util.format.percent
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.BoardInkSoft
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.theme.StopRed
import ir.metromax.ui.theme.lineColor

/**
 * The station sign: where you are, in large type on a dark board (as in the stations),
 * with the line's colour as a stripe, the previous and next stops, and the live status.
 * It also holds the start / stop button, so the main action is always in the same place.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StationBoard(
    state: TrackingState, network: MetroNetwork, onStart: () -> Unit, onStop: () -> Unit,
    /** Over the full-screen map: smaller type, no status pills, a little see-through. */
    compact: Boolean = false,
    /** Not tracking: a station found with the search box (null: no search box, the old "tracking off" line). */
    onFindStation: ((Int) -> Unit)? = null,
    /** Folds the board away (the arrow sits on the board itself, next to the search or the station's line). */
    onCollapse: (() -> Unit)? = null,
) {
    // Not tracking, with the search: only the search (and the fold arrow) and the start button - no "current station"
    // heading over an empty board (owner, Nov 2026).
    val searching = !state.trackingOn && onFindStation != null
    val estimate = state.estimate
    val station = estimate.stationId?.let { network.stationById[it] }
    val lines = station?.let { network.linesOf(it.id) }.orEmpty()
    // At an interchange the colour of the line we are on (its platform), not just the first line.
    val line = lines.firstOrNull { it.id == estimate.lineId } ?: lines.firstOrNull()
    val stripe = line?.let { lineColor(it.color) } ?: MetroYellow

    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(if (compact) BoardBg.copy(alpha = 0.94f) else BoardBg),
    ) {
        Box(Modifier.fillMaxWidth().height(if (compact) 5.dp else 8.dp).background(stripe))
        Column(Modifier.padding(horizontal = 18.dp, vertical = if (compact) 8.dp else 14.dp)) {
            // Wraps to a second row when the font is large or the screen narrow, instead of squeezing the label.
            if (searching) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { BoardSearch(network, onFindStation!!) }
                onCollapse?.let { FoldButton(it) }
            } else FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.current_station), style = MaterialTheme.typography.labelLarge,
                    color = OnBoardMuted, modifier = Modifier.weight(1f))
                onCollapse?.let { FoldButton(it) }
                if (lines.isNotEmpty()) LineBadges(lines, 26)
                if (state.trackingOn) {
                    // Red in every theme: stopping must never be mistaken for anything else.
                    Button(
                        onClick = onStop,
                        colors = ButtonDefaults.buttonColors(containerColor = StopRed, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 36.dp),
                    ) {
                        Icon(Icons.Default.Stop, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.stop_tracking_short))
                    }
                }
            }
            if (state.trackingOn) BrtStopLine(state, network)
            if (!searching) Spacer(Modifier.height(4.dp))
            if (!searching) Text(
                text = when {
                    !state.trackingOn -> stringResource(R.string.tracking_off)
                    station != null -> station.nameFa
                    else -> stringResource(R.string.live_searching)
                },
                style = if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge,
                color = if (station != null) OnBoard else OnBoardMuted,
                // A station's name is never cut short: long ones wrap as far as they need.
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start,
            )
            station?.nameEn?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = OnBoardMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }

            if (!state.trackingOn) {
                Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 54.dp),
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
                BoxWithConstraints {
                    // Side by side with an arrow while each half has room; else one under the other, full names.
                    if (maxWidth / 2 >= 150.dp.withFont()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StopLabel(stringResource(R.string.previous_station), previous?.nameFa, Modifier.weight(1f), TextAlign.Start)
                            // Points the way of travel (mirrored for right-to-left).
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = stripe, modifier = Modifier.padding(horizontal = 8.dp))
                            StopLabel(stringResource(R.string.next_station), next?.nameFa, Modifier.weight(1f), TextAlign.End)
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StopLabel(stringResource(R.string.previous_station), previous?.nameFa, Modifier.fillMaxWidth(), TextAlign.Start)
                            StopLabel(stringResource(R.string.next_station), next?.nameFa, Modifier.fillMaxWidth(), TextAlign.Start)
                        }
                    }
                }
            }

            if (compact) return@Column
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(BoardInkSoft)) {
                Box(Modifier.fillMaxWidth(estimate.probability.toFloat().coerceIn(0f, 1f)).height(4.dp).background(MetroYellow))
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
        Text(name ?: "—", style = MaterialTheme.typography.titleMedium, color = OnBoard, textAlign = align, modifier = Modifier.fillMaxWidth())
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

/** The GPS is near a BRT stop: its name and how far (the pulsing dot of the map). */
@Composable
private fun BrtStopLine(state: TrackingState, network: MetroNetwork) {
    val name = state.brtStopId?.let { network.stationById[it]?.nameFa } ?: return
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Icon(Icons.Default.DirectionsBus, null, tint = BoardAccent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.brt_near, name, persianDigits(state.brtStopDistanceM ?: 0)),
            style = MaterialTheme.typography.labelMedium, color = OnBoardMuted, modifier = Modifier.weight(1f),
        )
    }
}

/** Not tracking: a search box on the board (owner, Nov 2026); the station found is shown on the map. */
@Composable
private fun BoardSearch(network: MetroNetwork, onFind: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(OnBoard.copy(alpha = 0.10f))
            .clickable { open = true }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Search, null, tint = OnBoardMuted)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.search_station), style = MaterialTheme.typography.titleMedium, color = OnBoardMuted)
    }
    if (open) StationSearchDialog(network, onDismiss = { open = false }, onSelect = { open = false; onFind(it.id) }, modeFilter = true)
}

/** The arrow that folds the board away (it opens again from the small button left in its place). */
@Composable
private fun FoldButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Default.ExpandLess, stringResource(R.string.live_toggle_info), tint = OnBoardMuted)
    }
}
