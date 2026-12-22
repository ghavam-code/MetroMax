package ir.metromax.ui.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.theme.lineColor
import ir.metromax.data.settings.shown

/**
 * The whole route in one line of icons, for a glance before boarding:
 * board at A (towards X) -- change at B (towards Y) -- get off at C.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JourneySummary(times: JourneyTimes, network: MetroNetwork) {
    if (times.legs.isEmpty()) return
    fun name(id: Int?) = id?.let { network.stationById[it]?.shown() }.orEmpty()
    Card(colors = CardDefaults.cardColors(containerColor = BoardBg)) {
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                Box(Modifier
                    .width(22.dp)
                    .height(4.dp)
                    .background(color, CircleShape))
            }
            times.legs.lastOrNull()?.let { last ->
                SummaryChip(
                    Icons.Default.Flag,
                    Color(0xFF43A047),
                    name(last.alight),
                    stringResource(R.string.jv_sum_get_off)
                )
            }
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
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.22f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(station, color = OnBoard, style = MaterialTheme.typography.labelLarge)
        Text(" ($note)", color = OnBoardMuted, style = MaterialTheme.typography.labelMedium)
    }
}
