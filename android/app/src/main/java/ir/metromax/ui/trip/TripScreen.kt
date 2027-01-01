package ir.metromax.ui.trip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.tracking.contract.TrackingProblem
import ir.metromax.ui.components.Banner
import ir.metromax.model.MetroNetwork
import ir.metromax.planner.Place
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.rememberNow

/** The trip section: the ride being followed, else the form that plans and starts one. */
@Composable
fun TripScreen(vm: MainViewModel, onOpenLive: () -> Unit = {}) {
    val reference by vm.reference.collectAsStateWithLifecycle()
    val trip by vm.trip.collectAsStateWithLifecycle()
    val offlineCity by vm.offlineTripCity.collectAsStateWithLifecycle()
    val ref = reference ?: return

    /** Short route (icons) instead of the detailed one. */
    var summary by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(summary) { summary = false }
    // Times are recomputed every 15 s and at every new station.
    val now by rememberNow(15_000)
    val route = RouteView(now, TehranClock.secondOfDay(now), summary) { summary = !summary }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val tracking by vm.tracking.collectAsStateWithLifecycle()
        if (tracking.trackingOn && tracking.problem == TrackingProblem.GPS_POOR) {
            Banner(stringResource(R.string.warn_gps_poor))
        }
        val active = trip
        when {
            offlineCity == ref.city -> OfflineTrip(vm, ref, route, onOpenLive)
            active != null -> ActiveTrip(vm, ref, active, route)
            else -> {
                TripIllustration()
                TripPlanning(vm, ref, route, onOpenLive)
            }
        }
    }
}

/** What the route's drawing needs: the time now ([nowS] of the day) and which of its two forms is chosen. */
internal class RouteView(val now: Long, val nowS: Int, val summary: Boolean, val toggle: () -> Unit)

/** Metro station to metro station (or no destination yet): the tracked trip. Anything else is planned over metro, BRT and walking. */
internal fun isMetroOnly(network: MetroNetwork, origin: Place?, destination: Place?): Boolean {
    val destId = destination?.stationId
    val originId = origin?.stationId
    return destination == null ||
            (destId != null && !network.isBrtStation(destId) && (origin == null || (originId != null && !network.isBrtStation(
                originId
            ))))
}
