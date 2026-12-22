package ir.metromax.ui.medals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.history.LineCollection
import ir.metromax.model.Station
import ir.metromax.ui.theme.lineColor
import ir.metromax.ui.theme.lineInk
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

/** Keep the artwork beside the line name so progress and station details have the full row. */
@Composable
internal fun LineMedalCard(
    line: LineCollection,
    earned: Boolean,
    stations: Map<Int, Station>,
    initiallyOpen: Boolean = false
) {
    var open by rememberSaveable(line.line.id) { mutableStateOf(initiallyOpen) }
    val color = lineColor(line.line.color)
    val action = stringResource(if (open) R.string.medal_hide_stations else R.string.medal_show_stations)
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().clickable(onClickLabel = action) { open = !open }
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MedalImage(line, earned, MEDAL_SIZE)
                Column(Modifier.weight(1f)) {
                    Text(line.line.shown(), style = MaterialTheme.typography.titleMedium)
                    if (earned) Text(
                        stringResource(R.string.collection_badge_earned),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(action, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LinearProgressIndicator(
                progress = { line.percent / 100f },
                color = color,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                gapSize = 0.dp,
                drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
            )
            Text(
                stringResource(
                    R.string.medal_progress,
                    persianDigits(line.stamped.size),
                    persianDigits(line.stationIds.size - line.stamped.size),
                    persianDigits(line.percent)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (open) Stamps(line, stations)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Stamps(c: LineCollection, stations: Map<Int, Station>) {
    val color = lineColor(c.line.color)
    FlowRow(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        c.stationIds.forEach { id ->
            val name = stations[id]?.shown() ?: return@forEach
            val done = id in c.stamped
            val shape = RoundedCornerShape(10.dp)
            Row(
                Modifier
                    .clip(shape)
                    .background(if (done) color else MaterialTheme.colorScheme.surface)
                    .border(
                        BorderStroke(
                            1.dp,
                            if (done) color else MaterialTheme.colorScheme.outline
                        ), shape
                    )
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (done) {
                    Icon(
                        Icons.Default.CheckCircle,
                        stringResource(R.string.collection_stamped),
                        tint = lineInk(color),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    name,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    color = if (done) lineInk(color) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Leave room beside the artwork for the line name on narrow screens. */
private val MEDAL_SIZE = 64.dp
