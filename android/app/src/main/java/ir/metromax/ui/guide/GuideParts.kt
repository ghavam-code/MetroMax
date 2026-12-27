package ir.metromax.ui.guide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.R
import ir.metromax.data.guide.Attraction
import ir.metromax.data.guide.AttractionCategory
import ir.metromax.data.guide.Facility
import ir.metromax.data.guide.FacilityKind
import ir.metromax.data.guide.GuideData
import ir.metromax.model.AppLanguage
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.components.LineBadges
import ir.metromax.ui.components.withFont
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.shown
import ir.metromax.data.settings.shownAccess
import ir.metromax.data.settings.shownDesc
import ir.metromax.data.settings.shownHours
import ir.metromax.data.settings.shownName
import ir.metromax.data.settings.shownWhere
import ir.metromax.util.format.persianDigits

@Composable
internal fun CategoryTile(c: AttractionCategory, selected: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MetroYellow else MaterialTheme.colorScheme.outlineVariant
        ),
    ) {
        // As wide as the font needs; a long label takes a second line rather than "…".
        Column(
            Modifier
                .width(84.dp.withFont())
                .padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(painterResource(c.icon), null, Modifier.size(44.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(c.label),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StationRow(
    network: MetroNetwork,
    data: GuideData,
    stationId: Int,
    places: List<Attraction>,
    facilities: List<Facility>,
    onClick: () -> Unit
) {
    val station = network.stationById[stationId] ?: return
    val group = network.stations.filter { data.logicalOf(it.id) == stationId }.map { it.id }
        .ifEmpty { listOf(stationId) }
    val lines = group.flatMap { network.linesOf(it) }.distinctBy { it.id }
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                // The line badges go under a long name instead of being squeezed out by it.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(station.shown(), style = MaterialTheme.typography.titleMedium)
                    LineBadges(lines, 20)
                    FacilityKind.entries.filter { k -> facilities.any { it.k == k.key } }
                        .forEach { k ->
                            FacilityMark(
                                k,
                                18.dp,
                                MaterialTheme.colorScheme.primary,
                                stringResource(facilityLabel(k))
                            )
                        }
                }
                if (network.isBrtStation(stationId)) Text(
                    stringResource(R.string.guide_kind_brt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (places.isNotEmpty()) Text(
                    places.joinToString(" • ") { it.shownName() },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            // Up to three category icons, overlapping like a stack.
            Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                places.map { it.category }.distinct().take(3)
                    .forEach { Image(painterResource(it.icon), null, Modifier.size(38.dp)) }
            }
        }
    }
}

@Composable
internal fun AttractionCard(
    a: Attraction,
    network: MetroNetwork,
    showStation: Boolean,
    onStation: (() -> Unit)? = null
) {
    val c = a.category
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
            .let { m -> onStation?.let { m.clickable(onClick = it) } ?: m },
    ) {
        Row(Modifier.padding(14.dp)) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) { Image(painterResource(c.icon), null, Modifier.size(48.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.shownName(), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(c.label) + if (showStation) " • " + stringResource(
                        R.string.guide_station_of,
                        network.stationById[a.s]?.shown().orEmpty()
                    ) else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                val desc = a.shownDesc()
                if (desc.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(desc, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    a.shownAccess()?.let { InfoPill(Icons.AutoMirrored.Filled.DirectionsWalk, it) }
                    a.shownHours()?.let { InfoPill(Icons.Default.Schedule, it) }
                }
                a.m?.let { metres ->
                    val shown = if (AppLocale.current == AppLanguage.ENGLISH) metres.toString()
                    else persianDigits(metres)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.guide_straight, shown),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                a.p?.let { platform ->
                    network.stationById[platform]?.shown()?.let { name ->
                        Text(
                            stringResource(R.string.guide_platform, name),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A service's mark: the letters WC for a toilet (owner, Nov 2026: the sign people know), a bicycle for bike parking.
 * [size] is the icon's; the letters grow with the font.
 */
@Composable
internal fun FacilityMark(k: FacilityKind, size: Dp, tint: Color, description: String? = null) {
    when (k) {
        FacilityKind.WC -> Box(
            Modifier
                .heightIn(min = size)
                .border(1.5.dp, tint, RoundedCornerShape(4.dp))
                .padding(horizontal = 3.dp)
                .semantics { description?.let { contentDescription = it } },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "WC",
                color = tint,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.55f).sp,
                maxLines = 1
            )
        }

        FacilityKind.BIKE -> Icon(
            Icons.AutoMirrored.Filled.DirectionsBike,
            description,
            Modifier.size(size),
            tint = tint
        )
    }
}

internal fun facilityLabel(k: FacilityKind): Int = when (k) {
    FacilityKind.WC -> R.string.guide_wc
    FacilityKind.BIKE -> R.string.guide_bike
}

/** The station's toilets and bike parking, with where they are (as the metro published it). */
@Composable
internal fun FacilityCard(facilities: List<Facility>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FacilityKind.entries.forEach { k ->
                facilities.filter { it.k == k.key }.forEach { f ->
                    Row(verticalAlignment = Alignment.Top) {
                        FacilityMark(k, 20.dp, MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(facilityLabel(k)),
                                style = MaterialTheme.typography.titleSmall
                            )
                            val where = f.shownWhere()
                            if (where.isNotBlank()) Text(
                                where, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Chosen filter chips are yellow, like a chosen category tile (owner, Nov 2026). */
@Composable
internal fun yellowChip(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MetroYellow,
    selectedLabelColor = BoardInk,
    selectedLeadingIconColor = BoardInk,
)

@Composable
private fun InfoPill(icon: ImageVector, text: String) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
