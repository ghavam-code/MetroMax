package ir.metromax.ui.trip

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.model.TransitMode
import ir.metromax.planner.*
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Also appears on Live after automatic start. The user must choose before replacing a metro ride. */
@Composable
internal fun MetroClosedDialog(vm: MainViewModel, ref: ReferenceData) {
    val active by vm.trip.collectAsStateWithLifecycle()
    val guided by vm.guidedWay.collectAsStateWithLifecycle()
    val trip = active ?: return
    val plan = guided
    val from = plan?.from?.takeIf { plan.way.rides.isNotEmpty() }
        ?: trip.originId?.let(ref.network.stationById::get)?.let(::placeOfStation) ?: return
    val to = plan?.to?.takeIf { plan.way.rides.isNotEmpty() }
        ?: ref.network.stationById[trip.destinationId]?.let(::placeOfStation) ?: return
    var dismissed by rememberSaveable(trip, plan?.id) { mutableStateOf(false) }
    if (dismissed) return
    val result by key(ref, trip, plan) {
        produceState<Pair<MetroAvailability, PlannedWay?>?>(null) {
            value = withContext(Dispatchers.Default) {
                val now = System.currentTimeMillis()
                val seconds = TehranClock.secondOfDay(now)
                val routes = RouteAlternatives(
                    ref.network, ref.lineTimes, ir.metromax.data.settings.AppLocale.current,
                    ir.metromax.data.settings.AppLocale.unknownStation,
                )
                val way = plan?.way?.takeIf { it.rides.isNotEmpty() }
                    ?: routes.only(from, to, seconds, TransitMode.METRO) ?: return@withContext null
                val status = MetroAvailability.check(way, ref.timetable, now) {
                    ref.network.lineById[it]?.mode == TransitMode.METRO
                }
                if (status == MetroAvailability.OPEN || status == MetroAvailability.NO_METRO) return@withContext null
                status to routes.only(from, to, seconds, TransitMode.BRT)
            }
        }
    }
    val (status, bus) = result ?: return
    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text(stringResource(if (status == MetroAvailability.CLOSED)
            R.string.trip_metro_closed else R.string.trip_metro_unknown)) },
        text = { Text(stringResource(if (bus == null) R.string.trip_no_bus_option else R.string.trip_bus_option)) },
        confirmButton = {
            if (bus != null) TextButton(onClick = {
                val ride = AutomaticJourney.from(bus, ref.network, from.stationId, to) ?: return@TextButton
                if (vm.trip.value !== trip) return@TextButton
                dismissed = true
                vm.startTrip(
                    ride.destination, ride.origin,
                    GuidedWay(System.currentTimeMillis(), from, to, bus), ride.legs, to.kind,
                )
            }) { Text(stringResource(R.string.trip_choose_bus)) }
        },
        dismissButton = {
            TextButton(onClick = { dismissed = true }) { Text(stringResource(R.string.trip_keep_metro)) }
        }
    )
}
