@file:OptIn(ExperimentalLayoutApi::class)

package ir.metromax.ui.components

import ir.metromax.model.BrtPlatforms

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import ir.metromax.R
import ir.metromax.data.reference.LegacyBrtIds
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Station
import ir.metromax.model.TransitMode
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown
import ir.metromax.data.settings.shownSecondary

/** A field showing the chosen station; tapping it opens a searchable list. */
@Composable
fun StationPickerField(
    label: String,
    network: MetroNetwork,
    selectedId: Int?,
    onSelect: (Int?) -> Unit,
    emptyText: String = stringResource(R.string.trip_choose),
    allowClear: Boolean = false,
    modeFilter: Boolean = false,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val station = selectedId?.let { network.stationById[LegacyBrtIds.currentId(it)] }
    OutlinedCard(Modifier
        .fillMaxWidth()
        .clickable { open = true }) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(station?.shown() ?: emptyText, style = MaterialTheme.typography.titleMedium)
            }
            if (station != null) LineBadges(network.linesOf(station.id), 22)
            if (station != null && allowClear) {
                TextButton(onClick = { onSelect(null) }) { Text("✕") }
            }
        }
    }
    if (open) {
        StationSearchDialog(
            network,
            onDismiss = { open = false },
            onSelect = { onSelect(it.id); open = false },
            modeFilter = modeFilter
        )
    }
}

@Composable
fun StationSearchDialog(
    network: MetroNetwork,
    onDismiss: () -> Unit,
    onSelect: (Station) -> Unit,
    modeFilter: Boolean = false,
    /** Stations pinned for this choice (up to three) and how to change them; null = no pins here. */
    pins: List<Int> = emptyList(),
    onPinsChange: ((List<Int>) -> Unit)? = null,
    recentStations: List<Int> = emptyList(),
    onAutomatic: (() -> Unit)? = null,
    onPlatform: ((Station) -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    // A newly pinned station goes to the top: the list follows it there.
    var pinnedCount by remember { mutableStateOf(pins.size) }
    LaunchedEffect(pins) {
        if (pins.size > pinnedCount) list.animateScrollToItem(0)
        pinnedCount = pins.size
    }
    // With the filter: two ticks, metro on and BRT off to start with; each station says which it is.
    var metroOn by rememberSaveable { mutableStateOf(true) }
    var brtOn by rememberSaveable { mutableStateOf(false) }
    // Pinned stations come first; the filters do not hide them.
    val results = remember(network, query, metroOn, brtOn, modeFilter, pins) {
        val every = if (onPlatform == null) network.search(query, ir.metromax.data.settings.AppLocale.current)
            else network.stopSearch(query, ir.metromax.data.settings.AppLocale.current)
        val found = every
            .filter { !modeFilter || if (network.isBrtStation(it.id)) brtOn else metroOn }
        val byId = every.associateBy { it.id }
        val pinned = pins.mapNotNull { id ->
            val current = LegacyBrtIds.currentId(id)
            byId[if (onPlatform == null) current else BrtPlatforms.logical(current)]
        }.distinctBy { it.id }
        pinned + found.filter { f -> pinned.none { it.id == f.id } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
        title = {
            Column {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    placeholder = { Text(stringResource(R.string.search_station)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (modeFilter) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        // Yellow while on, plain while off.
                        val on = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MetroYellow,
                            selectedLabelColor = Color.Black
                        )
                        FilterChip(
                            selected = metroOn, onClick = { metroOn = !metroOn }, colors = on,
                            label = { Text(stringResource(R.string.filter_metro)) })
                        FilterChip(
                            selected = brtOn, onClick = { brtOn = !brtOn }, colors = on,
                            label = { Text(stringResource(R.string.filter_brt)) })
                        onAutomatic?.let { choose ->
                            TextButton(onClick = choose) { Text(stringResource(R.string.trip_origin_auto)) }
                        }
                    }
                }
                val recent = recentStations.mapNotNull { id -> network.stationById[LegacyBrtIds.currentId(id)] }
                if (recent.isNotEmpty() && query.isBlank()) {
                    Text(
                        stringResource(R.string.trip_recent_origins),
                        style = MaterialTheme.typography.labelMedium
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        recent.forEach { station ->
                            TextButton(onClick = { onSelect(station) }) {
                                Text(
                                    stringResource(
                                        R.string.trip_recent_origin_item,
                                        station.shown(),
                                        modeLabel(network, station)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        },
        text = {
            LazyColumn(
                Modifier.heightIn(max = 420.dp),
                state = list,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 8.dp),
            ) {
                items(results, key = { it.id }) { station ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(station) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // With the filter: "مترو خط ۳" / "BRT خط ۲" first, before the name, in the line's colour.
                        if (modeFilter) {
                            Text(
                                modeLabel(network, station),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = network.linesOf(station.id).firstOrNull()
                                    ?.let { lineColor(it.color) }
                                    ?: MaterialTheme.colorScheme.primary,
                                modifier = Modifier.widthIn(min = 72.dp))
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(station.shown(), style = MaterialTheme.typography.bodyLarge)
                            if (onPlatform == null) PlatformDirection(network, station.id)
                            else for (id in BrtPlatforms.platforms(station.id)) {
                                val platform = network.stationById[id] ?: continue
                                if (network.busPatterns[id].isNullOrEmpty()) continue
                                TextButton(onClick = { onPlatform(platform) }) {
                                    Column { PlatformDirection(network, id) }
                                }
                            }
                            station.shownSecondary()?.let { other ->
                                Text(
                                    other, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!modeFilter) {
                            Spacer(Modifier.width(8.dp))
                            LineBadges(network.linesOf(station.id), 20)
                        }
                        if (onPinsChange != null) {
                            val matching = pins.filter { id ->
                                val current = LegacyBrtIds.currentId(id)
                                current == station.id || (onPlatform != null && BrtPlatforms.logical(current) == station.id)
                            }
                            val pinned = matching.isNotEmpty()
                            IconButton(
                                onClick = {
                                    if (pinned) onPinsChange(pins - matching.toSet())
                                    else if (pins.size < 3) onPinsChange(pins + station.id)
                                },
                                enabled = pinned || pins.size < 3,
                            ) {
                                Icon(
                                    Icons.Default.PushPin, stringResource(R.string.pins_title),
                                    tint = if (pinned) MetroYellow else MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
    )
}

/** "مترو خط ۷" or "BRT خط ۳": which network a station is on, and its line(s). */
@Composable
private fun modeLabel(network: MetroNetwork, station: Station): String {
    val lines = network.linesOf(station.id)
    val metro = lines.filter { it.mode == TransitMode.METRO }
    val brt = lines.filter { it.mode == TransitMode.BRT }
    return listOfNotNull(
        metro.takeIf { it.isNotEmpty() }?.let { l ->
            stringResource(
                R.string.mode_metro_line,
                l.joinToString(stringResource(R.string.list_and_join)) { persianDigits(it.ref) })
        },
        brt.takeIf { it.isNotEmpty() }?.let { l ->
            stringResource(
                R.string.mode_brt_line,
                l.joinToString(stringResource(R.string.list_and_join)) {
                    persianDigits(it.ref.filter(Char::isDigit))
                })
        },
    ).joinToString(stringResource(R.string.list_comma_join))
}
