package ir.metromax.ui.trip

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.Banner

/** Shows the route without the start, travel estimates from tracking, or any location requests. */
@Composable
internal fun OfflineTrip(vm: MainViewModel, ref: ReferenceData, nowS: Int) {
    val plan by vm.offlineRoute.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    Banner(stringResource(R.string.trip_offline_mode)) {
        OutlinedButton(onClick = vm::cancelTrip, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.trip_offline_close))
        }
    }
    TripEnds(vm, ref, canTrack = false, offerLocation = false)
    if (places.origin == null) Banner(stringResource(R.string.trip_need_origin))
    plan?.takeIf { it.matches(places.origin, places.destination) }?.let { result ->
        val route = result.way
        if (route == null) Banner(stringResource(R.string.trip_no_route))
        else {
            RoutePlanView(route.way, ref.network, nowS)
            WayPanel(route.way, ref.network, ref.mapPlane, route.from, route.to)
        }
    }
}
