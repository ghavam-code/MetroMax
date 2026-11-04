package ir.metroyab.ui.components

import ir.metroyab.model.TransitMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metroyab.R
import ir.metroyab.model.Line
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.Station
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.lineColor

/** Round coloured badge with the line number, as on metro maps. */
@Composable
fun LineBadge(line: Line, size: Int = 26) {
    // Metro: a disc; BRT: a rounded square like its stops on the map, with the number only.
    val brt = line.mode == TransitMode.BRT
    Box(
        modifier = Modifier.size(size.dp).background(lineColor(line.color),
            if (brt) RoundedCornerShape((size * 0.25f).dp) else CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            persianDigits(if (brt) line.ref.filter(Char::isDigit) else line.ref), color = Color.White, fontWeight = FontWeight.Bold,
            fontSize = (size * 0.5).sp,
        )
    }
}

@Composable
fun LineBadges(lines: List<Line>, size: Int = 26) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { lines.forEach { LineBadge(it, size) } }
}

/** A card with a signage-style heading: short yellow bar, bold title. */
@Composable
fun SectionCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            if (title != null) {
                SectionTitle(title)
                Spacer(Modifier.height(10.dp))
            }
            content()
        }
    }
}

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 18.dp).background(MetroYellow, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

/** A coloured hint card (warnings, empty states). */
@Composable
fun Banner(text: String, color: Color = MaterialTheme.colorScheme.tertiaryContainer, action: (@Composable () -> Unit)? = null) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = color)) {
        Column(Modifier.padding(14.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (action != null) {
                Spacer(Modifier.height(6.dp))
                action()
            }
        }
    }
}

/** A field showing the chosen station; tapping it opens a searchable list. */
@Composable
fun StationPickerField(
    label: String,
    network: MetroNetwork,
    selectedId: Int?,
    onSelect: (Int?) -> Unit,
    emptyText: String = stringResource(R.string.trip_choose),
    allowClear: Boolean = false,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val station = selectedId?.let { network.stationById[it] }
    OutlinedCard(Modifier.fillMaxWidth().clickable { open = true }) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(station?.nameFa ?: emptyText, style = MaterialTheme.typography.titleMedium)
            }
            if (station != null) LineBadges(network.linesOf(station.id), 22)
            if (station != null && allowClear) {
                TextButton(onClick = { onSelect(null) }) { Text("✕") }
            }
        }
    }
    if (open) {
        StationSearchDialog(network, onDismiss = { open = false }, onSelect = { onSelect(it.id); open = false })
    }
}

@Composable
fun StationSearchDialog(network: MetroNetwork, onDismiss: () -> Unit, onSelect: (Station) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query) { network.search(query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
        title = {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                placeholder = { Text(stringResource(R.string.search_station)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(results, key = { it.id }) { station ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onSelect(station) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(station.nameFa, style = MaterialTheme.typography.bodyLarge)
                            Text(station.nameEn, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(8.dp))
                        LineBadges(network.linesOf(station.id), 20)
                    }
                    HorizontalDivider()
                }
            }
        },
    )
}
