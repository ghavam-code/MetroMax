package ir.metroyab.ui.guide

import ir.metroyab.ui.components.PermissionNeed
import ir.metroyab.ui.components.rememberPermissionGate
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metroyab.ui.shops.CommerceViewModel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.data.guide.Attraction
import ir.metroyab.data.guide.AttractionCategory
import ir.metroyab.data.guide.GuideData
import ir.metroyab.model.MetroNetwork
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.LineBadges
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.components.SectionTitle
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import ir.metroyab.ui.theme.lineColor

/**
 * Station guide: what is worth seeing near each station (curated from published guides),
 * browsable by category, line or name; each station page adds its shops and a route.
 */
@Composable
fun GuideScreen(vm: MainViewModel, onOpenShops: (Int) -> Unit, onRoute: () -> Unit) {
    val gate = rememberPermissionGate()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val guide by vm.guide.collectAsStateWithLifecycle()
    val state by vm.tracking.collectAsStateWithLifecycle()
    val network = reference?.network ?: return
    val data = guide ?: return
    var stationId by rememberSaveable { mutableStateOf<Int?>(null) }

    val open = stationId
    if (open != null) {
        BackHandler { stationId = null }
        StationPage(vm, network, data, open, onBack = { stationId = null }, onOpenShops = onOpenShops,
            onRoute = { gate(PermissionNeed.TRIP) { vm.startTrip(open, null); onRoute() } })
    } else {
        GuideHome(network, data, state.estimate.stationId, onStation = { stationId = it })
    }
}

@Composable
private fun GuideHome(network: MetroNetwork, data: GuideData, here: Int?, onStation: (Int) -> Unit) {
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var lineFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val cat = category?.let(AttractionCategory::of)
    val usedCategories = remember(data) { AttractionCategory.entries.filter { c -> data.places.any { it.category == c } } }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(BoardBg).padding(18.dp)) {
                Text(stringResource(R.string.guide_title), style = MaterialTheme.typography.headlineSmall, color = OnBoard)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.guide_subtitle, persianDigits(data.places.size), persianDigits(data.byStation.size)),
                    style = MaterialTheme.typography.bodyMedium, color = OnBoardMuted)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    listOf(AttractionCategory.PALACE, AttractionCategory.MUSEUM, AttractionCategory.PARK, AttractionCategory.TOWER,
                        AttractionCategory.BAZAAR, AttractionCategory.FUN).forEach {
                        Image(painterResource(it.icon), null, Modifier.size(44.dp))
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                placeholder = { Text(stringResource(R.string.guide_search)) },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(usedCategories) { c ->
                    CategoryTile(c, selected = cat == c) { category = if (cat == c) null else c.key }
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(network.lines) { l ->
                    FilterChip(selected = lineFilter == l.id, onClick = { lineFilter = if (lineFilter == l.id) null else l.id },
                        label = { Text(l.nameFa) },
                        leadingIcon = { Box(Modifier.size(10.dp).background(lineColor(l.color), RoundedCornerShape(5.dp))) })
                }
            }
        }

        // Near you: sights at the current station.
        val nearby = here?.let { data.byStation[it] }.orEmpty()
        if (nearby.isNotEmpty() && cat == null && query.isBlank()) {
            item { SectionTitle(stringResource(R.string.guide_near_you, network.stationById[here!!]?.nameFa.orEmpty())) }
            items(nearby) { AttractionCard(it, network, showStation = false) }
        }

        val q = query.trim()
        if (cat != null) {
            // A category: the places themselves, across all stations.
            val list = data.places.filter { it.category == cat && matches(network, it.s, lineFilter, q) }
            item { SectionTitle(stringResource(cat.label) + " • " + persianDigits(list.size)) }
            items(list) { a -> AttractionCard(a, network, showStation = true, onStation = { onStation(a.s) }) }
        } else {
            val stations = data.byStation.keys
                .filter { matches(network, it, lineFilter, q) }
                .sortedWith(compareByDescending<Int> { data.byStation[it]!!.size }.thenBy { network.stationById[it]?.nameFa })
            item { SectionTitle(stringResource(R.string.guide_stations, persianDigits(stations.size))) }
            items(stations, key = { it }) { id -> StationRow(network, id, data.byStation[id].orEmpty()) { onStation(id) } }
        }
    }
}

private fun matches(network: MetroNetwork, stationId: Int, line: String?, query: String): Boolean {
    if (line != null && network.linesOf(stationId).none { it.id == line }) return false
    if (query.isEmpty()) return true
    val station = network.stationById[stationId] ?: return false
    return network.search(query).any { it.id == station.id }
}

@Composable
private fun CategoryTile(c: AttractionCategory, selected: Boolean, onClick: () -> Unit) {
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
private fun StationRow(network: MetroNetwork, stationId: Int, places: List<Attraction>, onClick: () -> Unit) {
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
private fun AttractionCard(a: Attraction, network: MetroNetwork, showStation: Boolean, onStation: (() -> Unit)? = null) {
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

@Composable
private fun StationPage(
    vm: MainViewModel, network: MetroNetwork, data: GuideData, stationId: Int,
    onBack: () -> Unit, onOpenShops: (Int) -> Unit, onRoute: () -> Unit,
) {
    val station = network.stationById[stationId] ?: return
    val lines = network.linesOf(stationId)
    val places = data.byStation[stationId].orEmpty()
    val shopCount by viewModel<CommerceViewModel>().shopCounts.collectAsStateWithLifecycle()

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(BoardBg)) {
                Row(Modifier.fillMaxWidth().height(8.dp)) {
                    lines.forEach { Box(Modifier.weight(1f).height(8.dp).background(lineColor(it.color))) }
                }
                Column(Modifier.padding(start = 8.dp, end = 18.dp, top = 6.dp, bottom = 18.dp)) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = OnBoardMuted) }
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(station.nameFa, style = MaterialTheme.typography.headlineLarge, color = OnBoard)
                        Text(station.nameEn, style = MaterialTheme.typography.bodySmall, color = OnBoardMuted)
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LineBadges(lines, 28)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (lines.size > 1) stringResource(R.string.guide_interchange, lines.joinToString(" و ") { it.nameFa })
                                else lines.firstOrNull()?.nameFa.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium, color = OnBoard,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onRoute, colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = BoardInk)) {
                                Text(stringResource(R.string.guide_route_here))
                            }
                            OutlinedButton(onClick = { onOpenShops(stationId) }, border = BorderStroke(1.dp, OnBoardMuted)) {
                                Icon(Icons.Default.Storefront, null, tint = OnBoard, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                val n = shopCount[stationId] ?: 0
                                Text(stringResource(R.string.guide_shops, persianDigits(n)), color = OnBoard)
                            }
                        }
                    }
                }
            }
        }
        if (places.isEmpty()) {
            item { SectionCard { Text(stringResource(R.string.guide_no_places)) } }
        } else {
            item { SectionTitle(stringResource(R.string.guide_places, persianDigits(places.size))) }
            items(places) { AttractionCard(it, network, showStation = false) }
        }
    }
}
