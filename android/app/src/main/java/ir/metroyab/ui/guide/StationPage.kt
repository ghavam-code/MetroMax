package ir.metroyab.ui.guide

import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metroyab.ui.shops.CommerceViewModel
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.data.guide.GuideData
import ir.metroyab.model.MetroNetwork
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.LineBadges
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.components.SectionTitle
import ir.metroyab.util.format.persianDigits
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import ir.metroyab.ui.theme.lineColor

@Composable
internal fun StationPage(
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
