package ir.metromax.ui.trip

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.TripOrigin
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.MapPlane
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Station
import ir.metromax.model.distanceM
import ir.metromax.planner.LinkResult
import ir.metromax.planner.Place
import ir.metromax.ui.components.StationSearchDialog
import ir.metromax.data.settings.shown
import androidx.annotation.StringRes
import androidx.compose.runtime.LaunchedEffect

/** A user selecting the name accepts either heading. Recorded sightings remain exact. */
fun stopPlace(station: Station): Place {
    val place = placeOfStation(station)
    if (!ir.metromax.model.BrtPlatforms.isPlatform(station.id)) return place
    return place.copy(stationId = ir.metromax.model.BrtPlatforms.logical(station.id),
        kind = ir.metromax.model.PlaceKind.LOGICAL)
}

fun placeOfStation(station: Station): Place =
    Place(
        station.shown(),
        station.lat ?: 0.0,
        station.lon ?: 0.0,
        station.id,
        if (ir.metromax.model.BrtPlatforms.isPlatform(station.id)) {
            ir.metromax.model.PlaceKind.PLATFORM
        } else {
            ir.metromax.model.PlaceKind.STATION
        },
    )

/** The station nearest to a point, with its distance in metres. */
fun nearestStation(network: MetroNetwork, lat: Double, lon: Double): Pair<Station, Int>? =
    network.stations.mapNotNull { s ->
        if (s.lat != null && s.lon != null) s to distanceM(
            lat,
            lon,
            s.lat,
            s.lon
        ) else null
    }
        .minByOrNull { it.second }
        ?.let { (s, d) -> s to d.toInt() }

/** A point from a link or the GPS as a place, named after what it is and the station it is near. */
fun pointPlace(network: MetroNetwork, found: LinkResult.Found, base: String, near: String): Place {
    val station = nearestStation(network, found.lat, found.lon)?.first?.shown()
    val title = found.name?.takeIf { it.isNotBlank() } ?: base
    return Place(
        if (station != null) "$title • ${near.format(station)}" else title,
        found.lat,
        found.lon
    )
}

/**
 * One end of the trip: a station from the search (with the metro / BRT ticks), the user's own
 * position, or a place from a copied link. Shows the place's name; clear it with the cross.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceField(
    @StringRes label: Int,
    place: Place?,
    network: MetroNetwork,
    plane: MapPlane,
    emptyText: String,
    onPick: (Place?) -> Unit,
    /** Up to [MAX_PINS] stations kept for this end only (the origin's and the destination's differ). */
    pins: List<Int>,
    onPinsChange: (List<Int>) -> Unit,
    onMyLocation: (() -> Unit)? = null,
    message: String? = null,
    recentStations: List<Int> = emptyList(),
    onAutomatic: (() -> Unit)? = null,
    onOpenRequested: (() -> Unit)? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var onMap by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(onOpenRequested != null) {
        if (onOpenRequested != null) {
            open = true
            onOpenRequested()
        }
    }
    val pointName = stringResource(R.string.place_point)
    val nearText = stringResource(R.string.place_near)
    Column {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open = true },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (label == R.string.trip_destination) Icons.Default.LocationOn else Icons.Default.TripOrigin,
                    null, Modifier.padding(end = 12.dp), tint = MaterialTheme.colorScheme.primary,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        place?.shown(network) ?: emptyText,
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (place?.kind == ir.metromax.model.PlaceKind.PLATFORM) {
                        place.stationId?.let { ir.metromax.ui.components.PlatformDirection(network, it) }
                    }
                }
                if (place != null) TextButton(onClick = { onPick(null) }) { Text("\u2715") }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            onMyLocation?.let { TextButton(onClick = it) { Text(stringResource(R.string.place_my_location)) } }
            TextButton(onClick = { onMap = true }) { Text(stringResource(R.string.place_on_map)) }
        }
        message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
    if (open) {
        StationSearchDialog(
            network,
            onDismiss = { open = false },
            onSelect = { onPick(stopPlace(it)); open = false },
            onPlatform = { onPick(placeOfStation(it)); open = false },
            modeFilter = true,
            pins = pins,
            onPinsChange = onPinsChange,
            recentStations = recentStations,
            onAutomatic = onAutomatic?.let { choose -> { choose(); open = false } },
        )
    }
    if (onMap) {
        MapPickerDialog(
            network, plane, onDismiss = { onMap = false },
            onPicked = { lat, lon ->
                onMap = false
                onPick(pointPlace(network, LinkResult.Found(lat, lon), pointName, nearText))
            },
        )
    }
}

const val MAX_PINS = 3
