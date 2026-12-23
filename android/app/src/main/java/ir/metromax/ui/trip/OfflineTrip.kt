package ir.metromax.ui.trip

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.model.MetroNetwork
import ir.metromax.planner.GuidedWay
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.Banner
import ir.metromax.data.settings.shown

/** Shows the planned route and lets the traveler start it explicitly. */
@Composable
internal fun OfflineTrip(
    vm: MainViewModel,
    ref: ReferenceData,
    routeView: RouteView,
    onOpenLive: () -> Unit
) {
    val plan by vm.offlineRoute.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    TripEnds(vm, ref, canTrack = false, offerLocation = false)
    TripAlarmSettings(vm, settings.alarmStopsBefore)
    if (places.origin == null) Banner(stringResource(R.string.trip_need_origin))
    plan?.takeIf { it.matches(places.origin, places.destination) }?.let { result ->
        val route = result.way
        if (route == null) Banner(stringResource(R.string.trip_no_route))
        else {
            OfflineTripStart(vm, ref.network, route, onOpenLive)
            OfflineJourney(route, ref.network, routeView)
            RoutePlanView(route.way, ref.network, routeView.nowS)
            WayPanel(route.way, ref.network, ref.mapPlane, route.from, route.to)
        }
    }
}

/** Draws planned stops using the live itinerary, without marking any station as reached. */
@Composable
internal fun OfflineJourney(way: GuidedWay, network: MetroNetwork, route: RouteView) {
    val times = remember(way, network, route.nowS / 15) {
        JourneyTimes.fromWay(
            network,
            way.way,
            route.nowS
        )
    }
    val destination = times.legs.lastOrNull()?.alight
    if (destination == null) {
        Text(stringResource(R.string.trip_to, way.to.shown(network)))
        return
    }
    JourneyHero(times, network, destination, times.stops, null)
    if (route.summary) JourneySummary(times, network)
    else JourneyTimeline(times, network, currentId = null, tracking = false)
    RouteModeButton(route.summary, route.toggle)
}
