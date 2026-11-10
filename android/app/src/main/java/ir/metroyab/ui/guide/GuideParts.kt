package ir.metroyab.ui.guide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.metroyab.R
import ir.metroyab.data.guide.Attraction
import ir.metroyab.data.guide.AttractionCategory
import ir.metroyab.model.MetroNetwork
import ir.metroyab.ui.components.LineBadges
import ir.metroyab.ui.theme.MetroYellow

@Composable
internal fun CategoryTile(c: AttractionCategory, selected: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MetroYellow else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.width(84.dp).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(c.icon), null, Modifier.size(44.dp))
            Spacer(Modifier.height(4.dp))
            Text(stringResource(c.label), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun StationRow(network: MetroNetwork, stationId: Int, places: List<Attraction>, onClick: () -> Unit) {
    val station = network.stationById[stationId] ?: return
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(station.nameFa, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(8.dp))
                    LineBadges(network.linesOf(stationId), 20)
                }
                Text(
                    places.joinToString(" • ") { it.name },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            // Up to three category icons, overlapping like a stack.
            Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                places.map { it.category }.distinct().take(3).forEach { Image(painterResource(it.icon), null, Modifier.size(38.dp)) }
            }
        }
    }
}

@Composable
internal fun AttractionCard(a: Attraction, network: MetroNetwork, showStation: Boolean, onStation: (() -> Unit)? = null) {
    val c = a.category
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().let { m -> onStation?.let { m.clickable(onClick = it) } ?: m },
    ) {
        Row(Modifier.padding(14.dp)) {
            Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) { Image(painterResource(c.icon), null, Modifier.size(48.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(c.label) + if (showStation) " • " + stringResource(R.string.guide_station_of, network.stationById[a.s]?.nameFa.orEmpty()) else "",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                Text(a.d, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    a.a?.let { InfoPill(Icons.AutoMirrored.Filled.DirectionsWalk, it) }
                    a.h?.let { InfoPill(Icons.Default.Schedule, it) }
                }
            }
        }
    }
}

@Composable
private fun InfoPill(icon: ImageVector, text: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
