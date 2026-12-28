package ir.metromax.ui.live

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.guide.GuideData
import ir.metromax.data.settings.AppSettings
import ir.metromax.model.Line
import ir.metromax.ui.theme.lineColor
import ir.metromax.ui.theme.lineInk
import ir.metromax.ui.trip.lineName
import ir.metromax.model.MapPlane
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.components.LocalReducedMotion
import ir.metromax.ui.map.BaseMap
import ir.metromax.ui.map.TRANSFER_SCALE
import ir.metromax.ui.map.drawStationBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ir.metromax.data.settings.shown
import ir.metromax.data.settings.shownSecondary

/** Keep typing and selection on the live map. Only read neighbourhoods once the passenger starts typing. */
@Composable
internal fun MapStationSearch(
    network: MetroNetwork,
    plane: MapPlane,
    guide: GuideData?,
    settings: AppSettings,
    onGuideNeeded: () -> Unit = {},
    onFind: (Int) -> Unit,
) = key(plane.city) {
    var query by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(false) }
    var requested by remember { mutableStateOf(false) }
    val reduced = LocalReducedMotion.current
    val manager = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val context = LocalContext.current.applicationContext
    val colors = MaterialTheme.colorScheme
    val pins = settings.pinnedDestinations + settings.pinnedOrigins
    val preferred = pins + settings.recentOrigins[plane.city.id].orEmpty()
    LaunchedEffect(requested) {
        if (requested && guide == null) onGuideNeeded()
    }
    val areas by produceState<List<SearchPoint>?>(null, requested, plane) {
        if (requested) value = withContext(Dispatchers.IO) {
            BaseMap.load(context, plane.city, placesOnly = true)?.places.orEmpty()
                .filter { it.kind >= 2 }
                .flatMap { place ->
                    listOf(place.name, place.nameEn)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .map { SearchPoint(it, place.x.toDouble(), place.y.toDouble()) }
                }
        }
    }
    var opened by remember { mutableStateOf(false) }
    val index by produceState<StationSuggestions?>(null, opened, network, areas, guide) {
        if (!opened) return@produceState
        value = withContext(Dispatchers.Default) {
            val coordinates = network.stations.mapNotNull { s ->
                val lon = s.lon ?: return@mapNotNull null
                val lat = s.lat ?: return@mapNotNull null
                s.id to SearchPoint(s.shown(), plane.x(lon), plane.y(lat))
            }.toMap()
            StationSuggestions(
                network,
                coordinates,
                areas.orEmpty(),
                guide?.places.orEmpty().flatMap { place ->
                    listOf(place.n, place.nEn).filter { it.isNotBlank() }.distinct().map { place.s to it }
                })
        }
    }
    val hits by key(query, active, index, preferred) {
        produceState<List<StationHit>?>(null) {
            if (active) value = withContext(Dispatchers.Default) { index?.find(query, preferred) }
        }
    }

    fun close() {
        manager.clearFocus()
        query = ""
    }

    fun choose(hit: StationHit) {
        close()
        onFind(hit.station.id)
    }
    BackHandler(enabled = active) { close() }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainer,
        shadowElevation = 4.dp
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (active) {
                    IconButton(onClick = { close() }) {
                        Icon(
                            Icons.Default.Close,
                            stringResource(R.string.map_close)
                        )
                    }
                } else {
                    IconButton(onClick = { requester.requestFocus() }) {
                        Icon(
                            Icons.Default.Search,
                            stringResource(R.string.search_station),
                            tint = colors.primary
                        )
                    }
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it; if (it.isNotBlank()) requested = true },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(requester)
                        .onFocusChanged {
                            active = it.isFocused
                            if (active) opened = true
                        },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    singleLine = true,
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        hits?.firstOrNull()?.let { choose(it) }
                    }),
                    decorationBox = { input ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (query.isEmpty()) Text(
                                stringResource(R.string.map_search_hint),
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            input()
                        }
                    },
                )
                AnimatedVisibility(
                    active && query.isNotEmpty(),
                    enter = if (reduced) EnterTransition.None else fadeIn(tween(130)) + expandHorizontally(
                        tween(160)
                    ),
                    exit = if (reduced) ExitTransition.None else fadeOut(tween(90)) + shrinkHorizontally(
                        tween(120)
                    )
                ) {
                    IconButton(onClick = { query = ""; requester.requestFocus() }) {
                        Icon(
                            Icons.AutoMirrored.Filled.Backspace,
                            stringResource(R.string.map_search_clear)
                        )
                    }
                }
            }
            var previous by remember { mutableStateOf<List<StationHit>?>(null) }
            SideEffect { if (active && hits != null) previous = hits }
            AnimatedVisibility(
                visible = active,
                enter = if (reduced) EnterTransition.None else fadeIn(tween(160)) + expandVertically(
                    tween(210),
                    Alignment.Top
                ),
                exit = if (reduced) ExitTransition.None else fadeOut(tween(90)) + shrinkVertically(
                    tween(150),
                    Alignment.Top
                ),
            ) {
                Column {
                    HorizontalDivider(color = colors.outlineVariant)
                    val results = hits ?: previous
                    if (results == null || (results.isEmpty() && requested && areas == null)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else if (results.isEmpty()) {
                        Text(
                            stringResource(R.string.map_search_empty),
                            Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else key(results) {
                        val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
                        LazyColumn(Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .searchThumb(scroll, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.52f)),
                            state = scroll,
                            contentPadding = PaddingValues(start = 8.dp, top = 12.dp, end = 16.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(results, key = { it.station.id }) { hit ->
                                SearchResult(
                                    hit,
                                    network,
                                    hit.station.id in pins,
                                    network.isBrtStation(hit.station.id),
                                    network.linesOf(hit.station.id)
                                ) { if (active && hits != null) choose(hit) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Use one shared map badge at a transfer while keeping every route number legible on its own colour. */
@Composable
private fun RouteLabels(bus: Boolean, lines: List<Line>, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val transfer = !bus && lines.size > 1
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (transfer) {
            Canvas(Modifier.size(32.dp)) {
                drawStationBadge(center, 14.dp.toPx() / TRANSFER_SCALE, lines)
            }
        }
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((index, line) in lines.ifEmpty { listOf(null) }.withIndex()) {
                val tint = line?.let { lineColor(it.color) } ?: colors.onSurface
                Surface(shape = MaterialTheme.shapes.small, color = tint, contentColor = lineInk(tint)) {
                    Row(Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (!transfer && index == 0) {
                            Surface(shape = MaterialTheme.shapes.extraSmall, color = lineInk(tint)) {
                                Icon(if (bus) Icons.Default.DirectionsBus else Icons.Default.DirectionsSubway,
                                    null, modifier = Modifier.padding(2.dp), tint = tint)
                            }
                        }
                        val label = if (line == null) {
                            stringResource(if (bus) R.string.map_search_bus else R.string.filter_metro)
                        } else lineName(line)
                        Text(label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

/** Show why a suggested station matched, distinguishing guide links from geographic proximity. */
@Composable
private fun SearchResult(hit: StationHit, network: MetroNetwork, pinned: Boolean, bus: Boolean, lines: List<Line>, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val routes = remember(lines) { lines.distinctBy { it.id } }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f))
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick)
                .heightIn(min = 56.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RouteLabels(bus, routes, Modifier.weight(0.9f, fill = false))
            Column(Modifier.weight(1f)) {
                Text(
                    hit.station.shown(),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface
                )
                if (bus) ir.metromax.model.BrtPlatforms.platforms(hit.station.id).forEach {
                    ir.metromax.ui.components.PlatformDirection(network, it)
                }
                val note = when {
                    hit.area != null -> stringResource(R.string.map_search_area, hit.area)
                    hit.landmark != null -> stringResource(R.string.map_search_place, hit.landmark)
                    else -> hit.station.shownSecondary().orEmpty()
                }
                if (note.isNotBlank()) Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (pinned) Icon(
                Icons.Default.PushPin, stringResource(R.string.map_search_pin),
                Modifier.size(18.dp), tint = colors.primary
            )
        }
    }
}
