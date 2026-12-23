package ir.metromax.ui.trip

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.planner.FavouriteTrip
import ir.metromax.planner.FavouriteTrips
import ir.metromax.planner.Place
import ir.metromax.profile.Feature
import ir.metromax.profile.can
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.components.rememberConfirm
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown
import ir.metromax.model.MetroNetwork

/** The saved trips of this city and the button that adds one. */
@Composable
internal fun FavouriteTripsPanel(vm: MainViewModel, ref: ReferenceData) {
    val all by vm.favourites.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    // Saved trips are a Pro feature (owner, Dec 2026).
    if (!profile.can(Feature.FAVOURITE_TRIPS)) return
    var adding by rememberSaveable { mutableStateOf(false) }
    FavouriteList(
        FavouriteTrips.of(all, settings.city), FavouriteTrips.isFull(all, settings.city),
        ref.network, onAdd = { adding = true }, onUse = vm::useFavourite, onDelete = vm::removeFavourite,
    )
    if (adding) {
        FavouriteDialog(vm, ref, onDismiss = { adding = false }) { name, origin, destination ->
            vm.addFavourite(name, origin, destination)
            adding = false
        }
    }
}

@Composable
internal fun FavouriteList(
    trips: List<FavouriteTrip>,
    full: Boolean,
    network: MetroNetwork,
    onAdd: () -> Unit,
    onUse: (FavouriteTrip) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val confirm = rememberConfirm(
        R.string.favourite_delete_title,
        R.string.favourite_delete_text,
        R.string.favourite_delete_yes
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (trips.isNotEmpty()) SectionTitle(stringResource(R.string.favourite_title))
        trips.forEach { trip ->
            OutlinedCard(Modifier
                .fillMaxWidth()
                .clickable { onUse(trip) }) {
                Row(
                    Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Star, null, tint = MetroYellow)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(trip.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(
                                R.string.travel_way,
                                trip.origin?.toPlace()?.shown(network)
                                    ?: stringResource(R.string.trip_origin_auto),
                                trip.destination.toPlace().shown(network)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { confirm { onDelete(trip.id) } }) {
                        Icon(
                            Icons.Default.Delete,
                            stringResource(R.string.favourite_delete, trip.name)
                        )
                    }
                }
            }
        }
        OutlinedButton(
            onClick = onAdd,
            enabled = !full,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.favourite_add), textAlign = TextAlign.Center)
        }
        if (full) Text(
            pluralStringResource(
                R.plurals.favourite_full,
                FavouriteTrips.MAX_PER_CITY,
                persianDigits(FavouriteTrips.MAX_PER_CITY),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** A destination and short name suffice; an optional fixed origin overrides detection. */
@Composable
private fun FavouriteDialog(
    vm: MainViewModel,
    ref: ReferenceData,
    onDismiss: () -> Unit,
    onSave: (String, Place?, Place) -> Unit
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    // A new favourite always starts in automatic-origin mode.
    var origin by remember { mutableStateOf<Place?>(null) }
    var destination by remember { mutableStateOf(places.destination) }
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.favourite_add)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlaceField(
                    R.string.trip_origin,
                    origin,
                    ref.network,
                    ref.mapPlane,
                    stringResource(R.string.trip_origin_auto),
                    onPick = { origin = it },
                    pins = settings.pinnedOrigins,
                    onPinsChange = { list -> vm.updateSettings { it.copy(pinnedOrigins = list) } },
                )
                PlaceField(
                    R.string.trip_destination,
                    destination,
                    ref.network,
                    ref.mapPlane,
                    stringResource(R.string.trip_choose),
                    onPick = { destination = it },
                    pins = settings.pinnedDestinations,
                    onPinsChange = { list -> vm.updateSettings { it.copy(pinnedDestinations = list) } },
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = FavouriteTrips.cleanName(it) },
                    singleLine = true,
                    label = {
                        Text(
                            stringResource(
                                R.string.favourite_name,
                                persianDigits(FavouriteTrips.NAME_MAX)
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            val from = origin
            val to = destination
            TextButton(
                onClick = { if (to != null) onSave(name, from, to) },
                enabled = to != null && name.isNotBlank(),
            ) { Text(stringResource(R.string.favourite_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
