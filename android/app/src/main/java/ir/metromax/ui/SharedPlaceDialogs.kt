package ir.metromax.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.model.distanceM
import ir.metromax.planner.Place
import ir.metromax.data.settings.shown
import ir.metromax.ui.trip.pointPlace
import ir.metromax.util.format.persianDigits
import java.util.Locale

/**
 * A place another app shared (a Google Maps, Neshan, Balad or Waze link, a `geo:` point): asks
 * "origin or destination?" - destination first; once a destination is set, the next place is
 * offered as the origin - and then opens the trip section, which routes between the two.
 */
@Composable
fun SharedPlaceDialogs(vm: MainViewModel, onTrip: () -> Unit) {
    val shared by vm.sharedPlace.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val failed by vm.linkFailed.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val point = stringResource(R.string.place_point)
    val near = stringResource(R.string.place_near)

    shared?.let { found ->
        val network = reference?.network
        val place = network?.let { pointPlace(it, found, point, near) } ?: Place(
            point,
            found.lat,
            found.lon
        )
        // Destination by default; with a destination already chosen, this one is the origin.
        val originFirst = places.destination != null && places.origin == null
        fun choose(asOrigin: Boolean) {
            if (asOrigin) vm.setOrigin(place) else vm.setDestination(place)
            vm.clearSharedPlace()
            onTrip()
        }
        // Within reach of this city's metro (Settings): 30 km around its stations.
        val inCity = network?.stations.orEmpty().any { s ->
            val la = s.lat
            val lo = s.lon
            la != null && lo != null && distanceM(found.lat, found.lon, la, lo) <= 30_000.0
        }
        AlertDialog(
            onDismissRequest = vm::clearSharedPlace,
            title = { Text(stringResource(R.string.shared_title)) },
            text = {
                Column {
                    Text(network?.let { place.shown(it) } ?: place.name)
                    Text(
                        stringResource(
                            R.string.coord_pair,
                            persianDigits("%.5f".format(Locale.US, found.lat)),
                            persianDigits("%.5f".format(Locale.US, found.lon)),
                        )
                    )
                    if (!inCity) Text(stringResource(R.string.place_outside))
                }
            },
            confirmButton = {
                Button(onClick = { choose(originFirst) }) {
                    Text(stringResource(if (originFirst) R.string.shared_as_origin else R.string.shared_as_destination))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { choose(!originFirst) }) {
                        Text(stringResource(if (originFirst) R.string.shared_as_destination else R.string.shared_as_origin))
                    }
                    TextButton(onClick = vm::clearSharedPlace) { Text(stringResource(R.string.shared_cancel)) }
                }
            },
        )
    }
    if (failed) {
        AlertDialog(
            onDismissRequest = vm::clearLinkFailed,
            title = { Text(stringResource(R.string.link_failed_title)) },
            text = { Text(stringResource(R.string.link_failed_text)) },
            confirmButton = { TextButton(onClick = vm::clearLinkFailed) { Text(stringResource(R.string.common_ok)) } },
        )
    }
}
