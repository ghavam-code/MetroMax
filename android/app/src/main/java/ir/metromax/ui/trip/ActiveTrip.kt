package ir.metromax.ui.trip

import ir.metromax.planner.tripLegs
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.engine.Trip
import ir.metromax.model.TransitMode
import ir.metromax.planner.TripPlanner
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.rememberConfirm

/** The ride being followed: where it goes, the stations to come and, for a mixed way, the whole of it. */
@Composable
internal fun ActiveTrip(vm: MainViewModel, ref: ReferenceData, active: Trip, route: RouteView) {
    val network = ref.network
    val state by vm.tracking.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val confirmCancel = rememberConfirm(R.string.confirm_cancel_title, R.string.confirm_cancel_text, R.string.confirm_cancel_yes)
    val origin = places.origin
    val destination = places.destination
    val nowS = route.nowS
    val destinationName = network.stationById[active.destinationId]?.nameFa.orEmpty()

    // Cancel at the top too, opposite the destination, in red.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.trip_to, destinationName), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Button(
            onClick = { confirmCancel(vm::cancelTrip) },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
        ) { Text(stringResource(R.string.trip_cancel)) }
    }
    val mixed = destination != null && !isMetroOnly(network, origin, destination)
    if (mixed) Text(
        stringResource(R.string.trip_final_destination, destination?.name.orEmpty()),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val progress = state.estimate.trip
    val plan = progress?.plan.orEmpty()
    if (plan.size < 2) {
        SectionCard(stringResource(R.string.trip_to, destinationName)) { Text(stringResource(R.string.waiting_first_station)) }
    } else {
        val times = remember(plan, state.schedule?.journey, nowS / 15, state.estimate.stationId) {
            JourneyTimes.of(network, plan, state.schedule?.journey, nowS)
        }
        JourneyHero(times, network, active.destinationId, progress?.totalStops, progress?.stopsLeft)
        if (route.summary) JourneySummary(times, network)
        else JourneyTimeline(times, network, state.estimate.stationId, walking = state.walk.walking)
        RouteModeButton(route.summary, route.toggle)
    }
    if (mixed && destination != null) {
        // Where to go and which stations to take, whole way: from the station the train is at (else from the start).
        val from = state.estimate.stationId?.let { id -> network.stationById[id]?.let(::placeOfStation) } ?: origin
        if (from != null) {
            val planner = remember(network, ref.lineTimes) { TripPlanner(network, ref.lineTimes) }
            val way = remember(from, destination, nowS / 60) { planner.plan(from, destination, nowS) }
            if (way != null) {
                RoutePlanView(way, network, nowS, tracked = when {
                    way.tripLegs { network.lineById[it]?.mode }.isNotEmpty() -> way.rides
                    state.transit == TransitMode.BRT -> way.rides.filter { network.lineById[it.lineId]?.mode == TransitMode.BRT }
                    else -> way.metroPart { network.lineById[it]?.mode == TransitMode.METRO }?.rides.orEmpty()
                })
                // The map of a mixed way sits under the suggested route.
                WayPanel(way, network, ref.mapPlane, from, destination)
            }
        }
    }
    OutlinedButton(onClick = { confirmCancel(vm::cancelTrip) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.trip_cancel)) }
}
