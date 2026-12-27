package ir.metromax.ui.trip

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.planner.GuidedWay
import ir.metromax.profile.Feature
import ir.metromax.profile.can
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.permissions.PermissionNeed
import ir.metromax.ui.components.permissions.rememberPermissionGate

private val TripGreen = Color(0xFF167447)

/** Lets the traveler explicitly start tracking a route they already planned for the selected city. */
@Composable
internal fun OfflineTripStart(
    vm: MainViewModel,
    network: MetroNetwork,
    way: GuidedWay,
    onStart: () -> Unit = {}
) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val journey =
        remember(way, network) { AutomaticJourney.from(way.way, network, way.from.stationId, way.to) }
    val gate = rememberPermissionGate()
    Button(
        onClick = {
            if (journey != null) gate(PermissionNeed.TRIP) {
                val (destId, destKind) = way.to.trackedDestination(journey.destination)
                vm.startTrip(destId, journey.origin, way, journey.legs, destKind)
                onStart()
            }
        },
        enabled = journey != null && profile.can(Feature.TRIP_TRACKING),
        colors = ButtonDefaults.buttonColors(
            containerColor = TripGreen,
            contentColor = Color.White
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) { Text(stringResource(R.string.tab_trip)) }
}
