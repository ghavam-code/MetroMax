package ir.metromax.ui.guide

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metromax.R
import ir.metromax.data.guide.GuideData
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.components.LineBadges
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.shops.CommerceViewModel
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown
import ir.metromax.data.settings.shownSecondary

@Composable
internal fun StationPage(
    vm: MainViewModel, network: MetroNetwork, data: GuideData, stationId: Int,
    onBack: () -> Unit, onOpenShops: (Int) -> Unit, onRoute: () -> Unit,
) {
    val logicalId = data.logicalOf(stationId)
    val station = network.stationById[logicalId] ?: network.stationById[stationId] ?: return
    val groupIds = network.stations.filter { data.logicalOf(it.id) == logicalId }.map { it.id }
        .ifEmpty { listOf(logicalId) }
    val lines = groupIds.flatMap { network.linesOf(it) }.distinctBy { it.id }
    val places = data.placesOf(logicalId)
    val brt = network.isBrtStation(logicalId)
    val shopCount by viewModel<CommerceViewModel>().shopCounts.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.ensureStories() }
    val stories by vm.stories.collectAsStateWithLifecycle()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(BoardBg)) {
                Row(Modifier
                    .fillMaxWidth()
                    .height(8.dp)) {
                    lines.forEach {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(8.dp)
                                .background(lineColor(it.color))
                        )
                    }
                }
                Column(Modifier.padding(start = 8.dp, end = 18.dp, top = 6.dp, bottom = 18.dp)) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            null,
                            tint = OnBoardMuted
                        )
                    }
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(
                            station.shown(),
                            style = MaterialTheme.typography.headlineLarge,
                            color = OnBoard
                        )
                        Text(
                            stringResource(if (brt) R.string.guide_kind_brt else R.string.guide_kind_metro),
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnBoardMuted,
                        )
                        if (brt) {
                            val routes = groupIds.flatMap { network.busPatterns[it].orEmpty() }.distinctBy { it.id }
                            routes.forEach { route ->
                                Text(
                                    stringResource(R.string.guide_direction, route.shown()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnBoardMuted,
                                )
                            }
                            if (groupIds.size == 1) {
                                Text(
                                    stringResource(R.string.guide_one_way),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnBoardMuted,
                                )
                            } else {
                                groupIds.forEach { pid ->
                                    network.stationById[pid]?.shown()?.let { name ->
                                        Text(
                                            stringResource(R.string.guide_platform_of, name),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = OnBoardMuted,
                                        )
                                    }
                                }
                            }
                        }
                        station.shownSecondary()?.let { other ->
                            Text(
                                other,
                                style = MaterialTheme.typography.bodySmall,
                                color = OnBoardMuted
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LineBadges(lines, 28)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (lines.size > 1) stringResource(
                                    R.string.guide_interchange,
                                    lines.joinToString(stringResource(R.string.guide_line_join)) { it.shown() })
                                else lines.firstOrNull()?.shown().orEmpty(),
                                style = MaterialTheme.typography.bodyMedium, color = OnBoard,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        val routeButton: @Composable (Modifier) -> Unit = { m ->
                            Button(
                                onClick = onRoute,
                                modifier = m,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MetroYellow,
                                    contentColor = BoardInk
                                )
                            ) {
                                Text(
                                    stringResource(R.string.guide_route_here),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        if (brt) {
                            ActionRow(routeButton)
                        } else {
                            ActionRow(
                                routeButton,
                                { m ->
                                    OutlinedButton(
                                        onClick = { onOpenShops(stationId) },
                                        modifier = m,
                                        border = BorderStroke(1.dp, OnBoardMuted)
                                    ) {
                                        Icon(
                                            Icons.Default.Storefront,
                                            null,
                                            tint = OnBoard,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        val n = shopCount[stationId] ?: 0
                                        Text(
                                            stringResource(R.string.guide_shops, persianDigits(n)),
                                            color = OnBoard,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        data.facilitiesOf[logicalId]?.let { f -> item { FacilityCard(f) } }
        stories?.byStation?.get(logicalId)?.let { s -> item { StoryCard(s) } }
        if (places.isEmpty()) {
            item { SectionCard { Text(stringResource(R.string.guide_no_places)) } }
        } else {
            item { SectionTitle(stringResource(R.string.guide_places, persianDigits(places.size))) }
            items(places) { AttractionCard(it, network, showStation = false) }
        }
    }
}
