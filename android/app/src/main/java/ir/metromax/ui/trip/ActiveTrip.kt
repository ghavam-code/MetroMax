package ir.metromax.ui.trip

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.engine.Trip
import ir.metromax.model.TransitMode
import ir.metromax.planner.TripPlanner
import ir.metromax.planner.tripLegs
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.rememberConfirm
import ir.metromax.data.settings.shown
import ir.metromax.data.settings.AppLocale
import ir.metromax.planner.PlannedWay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The ride being followed: where it goes, the stations to come and, for a mixed way, the whole of it. */
@Composable
internal fun ActiveTrip(vm: MainViewModel, ref: ReferenceData, active: Trip, route: RouteView) {
    val network = ref.network
    val state by vm.tracking.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val confirmCancel = rememberConfirm(R.string.confirm_cancel_title, R.string.confirm_cancel_text, R.string.confirm_cancel_yes)
    val guided by vm.guidedWay.collectAsStateWithLifecycle()
    val origin = places.origin
    val destination = places.destination
    val nowS = route.nowS
    val destinationName = network.stationById[active.destinationId]?.shown()
        ?: destination?.shown(network).orEmpty()

    TripHeading(destinationName) { confirmCancel(vm::cancelTrip) }
    if (state.detection?.mode == null && state.transit == TransitMode.BRT && state.trackingOn) {
        Text(stringResource(R.string.trip_detection_pending))
    }
    state.estimate.trip?.let { BoardingHint(network, it, guided, state.estimate.stationId) }
    val itinerary = state.mixedRoute
    if (itinerary != null && itinerary.legs == active.legs) {
        state.estimate.trip?.takeIf { it.plan.size >= 2 }?.let { progress ->
            val end = itinerary.legs[itinerary.active].toId
            Text(stringResource(R.string.trip_active_segment, network.stationById[end]?.shown().orEmpty()))
            val times = remember(network, progress.plan, state.schedule?.journey, nowS / 15) {
                JourneyTimes.of(network, progress.plan, state.schedule?.journey, nowS)
            }
            JourneyHero(times, network, end, progress.totalStops, progress.stopsLeft)
        }
        MixedJourney(itinerary, network, guided, state.estimate.stationId, route.summary)
        RouteModeButton(route.summary, route.toggle)
        guided?.let { WayPanel(it.way, network, ref.mapPlane, it.from, it.to) }
        return
    }
    val mixed = destination != null && (!isMetroOnly(network, origin, destination) ||
        guided?.way?.rides?.any { network.lineById[it.lineId]?.mode == TransitMode.BRT } == true)
    if (mixed) Text(
        stringResource(R.string.trip_final_destination, destination.shown(network)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val progress = state.estimate.trip
    val plan = progress?.plan.orEmpty()
    if (plan.size < 2) {
        SectionCard(
            stringResource(
                R.string.trip_to,
                destinationName
            )
        ) { Text(stringResource(R.string.waiting_first_station)) }
    } else {
        val times = remember(plan, state.schedule?.journey, nowS / 15, state.estimate.stationId) {
            JourneyTimes.of(network, plan, state.schedule?.journey, nowS)
        }
        JourneyHero(times, network, active.destinationId, progress?.totalStops, progress?.stopsLeft)
        if (route.summary) JourneySummary(times, network)
        else JourneyTimeline(times, network, state.estimate.stationId, walking = state.walk.walking)
        RouteModeButton(route.summary, route.toggle)
    }
    if (mixed) {
        // Where to go and which stations to take, whole way: from the station the train is at (else from the start).
        val from =
            state.estimate.stationId?.let { id -> network.stationById[id]?.let(::placeOfStation) }
                ?: guided?.from ?: origin
        if (from != null) {
            val selected = guided?.takeIf { it.way.rides.isNotEmpty() }
            val language = AppLocale.current
            val fallback = androidx.compose.runtime.produceState<PlannedWay?>(
                null, from, destination, selected, nowS / 60, language
            ) {
                if (selected == null) value = withContext(Dispatchers.Default) {
                    TripPlanner(
                        network, ref.lineTimes, language = language,
                        unknownStation = AppLocale.unknownStation,
                    )
                        .plan(from, destination, nowS)
                }
            }
            val way = selected?.way ?: fallback.value
            if (way != null) {
                RoutePlanView(
                    way, network, nowS, tracked = when {
                    way.tripLegs { network.lineById[it]?.mode }.isNotEmpty() -> way.rides
                    state.transit == TransitMode.BRT -> way.rides.filter { network.lineById[it.lineId]?.mode == TransitMode.BRT }
                    else -> way.metroPart { network.lineById[it]?.mode == TransitMode.METRO }?.rides.orEmpty()
                }
                )
                // The map of a mixed way sits under the suggested route.
                WayPanel(way, network, ref.mapPlane, selected?.from ?: from, destination)
            }
        }
    }
    OutlinedButton(
        onClick = { confirmCancel(vm::cancelTrip) },
        modifier = Modifier.fillMaxWidth()
    ) { Text(stringResource(R.string.trip_cancel)) }
}
