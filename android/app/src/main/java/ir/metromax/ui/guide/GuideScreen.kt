package ir.metromax.ui.guide

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.guide.AttractionCategory
import ir.metromax.data.guide.FacilityKind
import ir.metromax.data.guide.GuideData
import ir.metromax.data.guide.Attraction
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode
import ir.metromax.planner.Place
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.components.permissions.PermissionNeed
import ir.metromax.ui.components.permissions.rememberPermissionGate
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.shown
import ir.metromax.model.SearchText

/**
 * Station guide: what is worth seeing near each station (curated from published guides),
 * browsable by category, line or name; each station page adds its shops and a route.
 */
@Composable
fun GuideScreen(
    vm: MainViewModel,
    onOpenShops: (Int) -> Unit,
    onRoute: () -> Unit,
    onPlanTrip: () -> Unit = onRoute,
) {
    val gate = rememberPermissionGate()
    val reference by vm.reference.collectAsStateWithLifecycle()
    var stationId by rememberSaveable { mutableStateOf<Int?>(null) }
    val catalog by vm.guide.collectAsStateWithLifecycle()
    var detail by remember(stationId) { mutableStateOf<GuideData?>(null) }
    LaunchedEffect(stationId) {
        val id = stationId
        if (id == null) vm.ensureGuide()
        else if (catalog == null) {
            try {
                detail = vm.stationGuide(id)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("GuideScreen", "Station unavailable: ${error.javaClass.simpleName}")
                vm.ensureGuide()
            }
        }
    }
    val guide = catalog ?: detail
    val tracking = vm.tracking.collectAsStateWithLifecycle()
    val here by remember(tracking) { derivedStateOf { tracking.value.estimate.stationId } }
    val network = reference?.network ?: return
    // The guide's places are Tehran's: another city (Settings) shows only those at its own stations.
    val data = remember(guide, network) {
        guide?.let { g ->
            GuideData(
                g.version,
                g.sources,
                g.places.filter { it.s in network.stationById },
                g.facilities.filter { it.s in network.stationById },
                g.brtLogical)
        }
    } ?: return
    var placeName by rememberSaveable { mutableStateOf<String?>(null) }
    var placeLat by rememberSaveable { mutableStateOf<Double?>(null) }
    var placeLon by rememberSaveable { mutableStateOf<Double?>(null) }

    val open = stationId
    if (open != null) {
        BackHandler { stationId = null; placeName = null; placeLat = null; placeLon = null }
        StationPage(
            vm, network, data, open, onBack = { stationId = null; placeName = null; placeLat = null; placeLon = null },
            onOpenShops = onOpenShops,
            onRoute = {
                gate(PermissionNeed.TRIP) {
                    val lat = placeLat
                    val lon = placeLon
                    val name = placeName
                    if (lat != null && lon != null && name != null) {
                        vm.setDestination(Place(name, lat, lon))
                        onPlanTrip()
                    } else {
                        val station = network.stationById[open]
                        if (station != null) {
                            vm.setDestination(
                                Place(
                                    station.shown(),
                                    station.lat ?: 0.0,
                                    station.lon ?: 0.0,
                                    open,
                                    data.choiceOf(open),
                                )
                            )
                        }
                        vm.startTrip(data.routeStation(open), null, destinationKind = data.choiceOf(open))
                        onRoute()
                    }
                }
            })
    } else {
        GuideHome(
            network, data, here,
            onStation = { stationId = it; placeName = null; placeLat = null; placeLon = null },
            onPlace = { place ->
                stationId = data.logicalOf(place.s)
                placeName = place.n
                placeLat = place.lat
                placeLon = place.lon
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuideHome(
    network: MetroNetwork,
    data: GuideData,
    here: Int?,
    onStation: (Int) -> Unit,
    onPlace: (Attraction) -> Unit,
) {
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var lineFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var facility by rememberSaveable { mutableStateOf<String?>(null) }
    var modeFilter by rememberSaveable { mutableStateOf("all") }
    val cat = category?.let(AttractionCategory::of)
    val service = FacilityKind.entries.firstOrNull { it.key == facility }
    val usedCategories =
        remember(data) { AttractionCategory.entries.filter { c -> data.places.any { it.category == c } } }
    val groups = remember(network, data) {
        network.stations.groupBy({ data.logicalOf(it.id) }, { it.id })
    }

    // Resolve the query once, even when many attractions share one station.
    val q = query.trim()
    val found = remember(network, data, q) {
        if (q.isEmpty()) null else {
            val ids = network.search(q, AppLocale.current).mapTo(HashSet()) { it.id }
            val key = SearchText.normalize(q)
            data.places.filter {
                SearchText.normalize(it.n).contains(key) ||
                    SearchText.normalize(it.nEn).contains(key)
            }.forEach { ids += data.logicalOf(it.s) }
            ids.mapTo(HashSet()) { data.logicalOf(it) }
        }
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(BoardBg)
                    .padding(18.dp)
            ) {
                // Only the title (owner, Nov 2026: more room for the list); another city with nothing gathered yet says so.
                Text(
                    stringResource(R.string.guide_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = OnBoard
                )
                if (data.places.isEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.guide_city_soon),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnBoardMuted
                    )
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
            // The chosen one moves to the front (the right edge in this layout) and the row scrolls back there.
            val categoryRow = rememberLazyListState()
            LaunchedEffect(category) { if (categoryRow.canScrollBackward) categoryRow.scrollToItem(0) }
            val ordered =
                remember(usedCategories, cat) { usedCategories.sortedByDescending { it == cat } }
            LazyRow(state = categoryRow, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ordered, key = { it.key }) { c ->
                    CategoryTile(c, selected = cat == c) {
                        category = if (cat == c) null else c.key
                    }
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "all" to R.string.guide_filter_all,
                    "metro" to R.string.guide_filter_metro,
                    "brt" to R.string.guide_filter_brt,
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = modeFilter == key,
                        onClick = {
                            modeFilter = key
                            lineFilter = null
                        },
                        label = { Text(stringResource(label)) },
                        colors = yellowChip(),
                    )
                }
            }
        }
        item {
            val lineRow = rememberLazyListState()
            LaunchedEffect(lineFilter) { if (lineRow.canScrollBackward) lineRow.scrollToItem(0) }
            val orderedLines = remember(network, lineFilter, modeFilter) {
                network.lines.filter { line ->
                    when (modeFilter) {
                        "metro" -> line.mode != TransitMode.BRT
                        "brt" -> line.mode == TransitMode.BRT
                        else -> true
                    }
                }.sortedByDescending { it.id == lineFilter }
            }
            LazyRow(state = lineRow, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(orderedLines, key = { it.id }) { l ->
                    FilterChip(
                        selected = lineFilter == l.id,
                        onClick = { lineFilter = if (lineFilter == l.id) null else l.id },
                        label = { Text(l.shown()) },
                        colors = yellowChip(),
                        leadingIcon = {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .background(lineColor(l.color), RoundedCornerShape(5.dp))
                            )
                        })
                }
            }
        }
        if (data.facilities.isNotEmpty()) item {
            // Stations with a toilet or bike parking (the station list below then shows only those).
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FacilityKind.entries.forEach { k ->
                    val on = service == k
                    FilterChip(
                        selected = on, onClick = { facility = if (on) null else k.key },
                        label = { Text(stringResource(facilityLabel(k))) }, colors = yellowChip(),
                        leadingIcon = {
                            FacilityMark(
                                k,
                                18.dp,
                                if (on) BoardInk else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        })
                }
            }
        }

        // Near you: sights at the current station.
        val nearby = here?.let { data.placesOf(it) }.orEmpty()
        if (nearby.isNotEmpty() && cat == null && service == null && query.isBlank()) {
            item {
                SectionTitle(
                    stringResource(
                        R.string.guide_near_you,
                        network.stationById[here?.let(data::logicalOf)]?.shown().orEmpty()
                    )
                )
            }
            items(nearby) { AttractionCard(it, network, showStation = false, onStation = { onPlace(it) }) }
        }

        if (cat != null) {
            // A category: the places themselves, across all stations.
            val list =
                data.places.filter {
                    it.category == cat && matches(network, data, it.s, lineFilter, found, modeFilter, groups)
                }
            item { SectionTitle(stringResource(cat.label) + " • " + persianDigits(list.size)) }
            items(list) { a ->
                AttractionCard(
                    a,
                    network,
                    showStation = true,
                    onStation = { onPlace(a) })
            }
        } else {
            val withService = service?.let(data::stationsWith)
            // Stations with places first (most first), then those with only a toilet or bike parking (owner, Dec 2026:
            // they were missing from the list unless a service was chosen).
            val brtLogical = network.stations
                .filter { network.isBrtStation(it.id) }
                .map { data.logicalOf(it.id) }
                .distinct()
            val stations = (
                withService?.map { data.logicalOf(it) }
                    ?: (data.byStation.keys + data.facilitiesOf.keys + if (modeFilter != "metro") brtLogical else emptyList())
                )
                .map { data.logicalOf(it) }
                .distinct()
                .filter { matches(network, data, it, lineFilter, found, modeFilter, groups) }
                .sortedWith(compareByDescending<Int> {
                    data.byStation[it]?.size ?: 0
                }.thenBy { network.stationById[it]?.shown() })
            item {
                SectionTitle(
                    stringResource(
                        R.string.guide_stations,
                        persianDigits(stations.size)
                    )
                )
            }
            items(stations, key = { it }) { id ->
                StationRow(
                    network,
                    data,
                    id,
                    data.byStation[id].orEmpty(),
                    data.facilitiesOf[id].orEmpty()
                ) { onStation(id) }
            }
        }
    }
}

private fun matches(
    network: MetroNetwork,
    data: GuideData,
    stationId: Int,
    line: String?,
    found: Set<Int>?,
    modeFilter: String,
    groups: Map<Int, List<Int>> = emptyMap(),
): Boolean {
    val logical = data.logicalOf(stationId)
    val group = groups[logical] ?: network.stations.filter { data.logicalOf(it.id) == logical }.map { it.id }
        .ifEmpty { listOf(logical) }
    val brt = group.any(network::isBrtStation)
    if (modeFilter == "metro" && brt) return false
    if (modeFilter == "brt" && !brt) return false
    if (line != null && group.none { id -> network.linesOf(id).any { it.id == line } }) return false
    return found == null || logical in found || group.any { it in found }
}
