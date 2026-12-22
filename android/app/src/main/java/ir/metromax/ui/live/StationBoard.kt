package ir.metromax.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.ui.components.withFont
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

private val DRAG_DISTANCE = 16.dp
private val PAIR_WIDTH = 260.dp

/** Keep the next stop visible even when the passenger makes room for the map. */
@Composable
internal fun StationBoard(
    state: TrackingState,
    network: MetroNetwork,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onManage: () -> Unit,
) {
    val estimate = state.estimate
    val station = estimate.stationId?.let { network.stationById[it] }
    val current = station?.shown() ?: stringResource(R.string.live_searching)
    val next = estimate.nextStationId?.let { network.stationById[it]?.shown() }
    val previous = estimate.previousStationId?.let { network.stationById[it]?.shown() }
    val lines = station?.let { network.linesOf(it.id) }.orEmpty()
    val line = lines.firstOrNull { it.id == estimate.lineId } ?: lines.firstOrNull()
    val stripe = line?.let { lineColor(it.color) } ?: MetroYellow
    val action = stringResource(if (open) R.string.live_fold else R.string.live_unfold)
    val threshold = with(LocalDensity.current) { DRAG_DISTANCE.toPx() }
    var distance by remember { mutableFloatStateOf(0f) }
    val drag = Modifier.draggable(
        state = rememberDraggableState { distance += it },
        orientation = Orientation.Vertical,
        onDragStarted = { distance = 0f },
        onDragStopped = {
            if (distance > threshold) onOpenChange(true)
            if (distance < -threshold) onOpenChange(false)
        }
    )
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(BoardBg.copy(alpha = 0.98f))
            .then(if (open) Modifier else drag)
            .clickable(onClickLabel = action) { onOpenChange(!open) }
    ) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(stripe))
        if (!open) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(current, Modifier.weight(1f), color = OnBoard, style = MaterialTheme.typography.titleSmall)
                if (next != null) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = BoardAccent)
                    Text(next, Modifier.weight(1f), color = OnBoard, style = MaterialTheme.typography.titleSmall)
                }
                Icon(Icons.Default.ExpandMore, null, tint = OnBoardMuted)
            }
        } else {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp)) {
                StationHeading(current, onManage)
                BrtStopLine(state, network)
                if (previous != null || next != null) Neighbours(previous, next)
            }
            // Limit drag capture to the grip so long station names and trip details can still scroll.
            Box(Modifier.align(Alignment.CenterHorizontally).width(104.dp).height(20.dp).then(drag),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 4.dp).background(OnBoardMuted.copy(alpha = 0.55f), CircleShape))
            }
        }
    }
}

/** Move the action to its own row before it can crowd out a long station name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StationHeading(current: String, onManage: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < PAIR_WIDTH.withFont()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            Text(current, if (stacked) Modifier.fillMaxWidth() else Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge, color = OnBoard)
            Button(
                onClick = onManage,
                colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = BoardInk),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Route, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.live_manage))
            }
        }
    }
}

/** Show only known neighbours and give each the full width at large font sizes. */
@Composable
private fun Neighbours(previous: String?, next: String?) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (previous != null && next != null && maxWidth >= PAIR_WIDTH.withFont()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StopLabel(previous, false, Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null,
                    Modifier.padding(horizontal = 8.dp).size(18.dp), tint = BoardAccent)
                StopLabel(next, true, Modifier.weight(1f))
            }
        } else Column {
            previous?.let { StopLabel(it, false) }
            next?.let { StopLabel(it, true) }
        }
    }
}

/** The upcoming station has stronger contrast than the one left behind. */
@Composable
private fun StopLabel(name: String, next: Boolean, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(stringResource(if (next) R.string.next_station else R.string.previous_station),
            style = MaterialTheme.typography.labelSmall, color = OnBoardMuted)
        Text(name, style = MaterialTheme.typography.titleSmall, color = if (next) OnBoard else OnBoardMuted)
    }
}

/** The GPS is near a BRT stop: its name and how far (the pulsing dot of the map). */
@Composable
private fun BrtStopLine(state: TrackingState, network: MetroNetwork) {
    val name = state.brtStopId?.let { network.stationById[it]?.shown() } ?: return
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Icon(Icons.Default.DirectionsBus, null, tint = BoardAccent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.brt_near, name, persianDigits(state.brtStopDistanceM ?: 0)),
            style = MaterialTheme.typography.labelMedium,
            color = OnBoardMuted,
            modifier = Modifier.weight(1f),
        )
    }
}
