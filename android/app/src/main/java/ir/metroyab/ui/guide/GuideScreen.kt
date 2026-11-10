package ir.metroyab.ui.guide

import ir.metroyab.ui.components.PermissionNeed
import ir.metroyab.ui.components.rememberPermissionGate
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.data.guide.AttractionCategory
import ir.metroyab.data.guide.GuideData
import ir.metroyab.model.MetroNetwork
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.SectionTitle
import ir.metroyab.util.format.persianDigits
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
            item { SectionTitle(stringResource(R.string.guide_near_you, network.stationById[here]?.nameFa.orEmpty())) }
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
                .sortedWith(compareByDescending<Int> { data.byStation[it]?.size ?: 0 }.thenBy { network.stationById[it]?.nameFa })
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
