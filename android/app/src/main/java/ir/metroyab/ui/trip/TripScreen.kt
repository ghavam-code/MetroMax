package ir.metroyab.ui.trip

import ir.metroyab.profile.can
import ir.metroyab.sensors.currentFix
import ir.metroyab.planner.TripPlanner
import ir.metroyab.planner.LinkResult
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import android.content.ClipboardManager
import ir.metroyab.ui.components.PermissionNeed
import ir.metroyab.ui.components.rememberPermissionGate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.ui.components.rememberNow
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.PlannedStop
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.Banner
import ir.metroyab.ui.components.LineBadge
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.components.StationPickerField
import ir.metroyab.util.format.persianDigits
import ir.metroyab.schedule.TehranClock
import ir.metroyab.ui.live.JourneyLines
import ir.metroyab.ui.theme.lineColor
import ir.metroyab.model.TransitMode
import ir.metroyab.planner.Place
import ir.metroyab.profile.Feature
import ir.metroyab.ui.components.rememberConfirm
import ir.metroyab.ui.components.rememberConfirmMessage
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.MetroYellow

@Composable
fun TripScreen(vm: MainViewModel) {
    val gate = rememberPermissionGate()
    val confirmCancel = rememberConfirm(R.string.confirm_cancel_title, R.string.confirm_cancel_text, R.string.confirm_cancel_yes)
    val confirmMetroPart = rememberConfirmMessage(R.string.trip_metro_part_go)
    val reference by vm.reference.collectAsStateWithLifecycle()
    val state by vm.tracking.collectAsStateWithLifecycle()
    val trip by vm.trip.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val advisor by vm.advisor.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    // Planning is for everyone; following the ride (the alarm, the station we are at, the start found by itself) is Pro.
    val canTrack = profile.can(Feature.TRIP_TRACKING)
    val network = reference?.network ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val origin = places.origin
    val destination = places.destination
    var originMessage by remember { mutableStateOf<String?>(null) }
    var destinationMessage by remember { mutableStateOf<String?>(null) }
    val here = stringResource(R.string.place_here)
    val point = stringResource(R.string.place_point)
    val near = stringResource(R.string.place_near)
    val noLocation = stringResource(R.string.place_no_location)
    val noLink = stringResource(R.string.place_no_link)
    val clipboard = remember { { context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty() } }
    /** Short route (icons) instead of the detailed one. */
    var summary by rememberSaveable { mutableStateOf(false) }
    // Times are recomputed every 15 s and at every new station.
    val now by rememberNow(15_000)
    val nowS = TehranClock.secondOfDay(now)

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val active = trip
        if (active != null) {
            // Cancel at the top too, opposite the destination, in red.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.trip_to, network.stationById[active.destinationId]?.nameFa.orEmpty()),
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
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
                SectionCard(stringResource(R.string.trip_to, network.stationById[active.destinationId]?.nameFa.orEmpty())) {
                    Text(stringResource(R.string.waiting_first_station))
                }
            } else {
                val times = remember(plan, state.schedule?.journey, nowS / 15, state.estimate.stationId) {
                    JourneyTimes.of(network, plan, state.schedule?.journey, nowS)
                }
                JourneyHero(times, network, active.destinationId, progress?.totalStops, progress?.stopsLeft)
                if (summary) JourneySummary(times, network)
                else JourneyTimeline(times, network, state.estimate.stationId, walking = state.walk.walking)
                RouteModeButton(summary) { summary = !summary }
            }
            if (mixed && destination != null) {
                // Where to go and which stations to take, whole way: from the station the train is at (else from the start).
                val from = state.estimate.stationId?.let { id -> network.stationById[id]?.let(::placeOfStation) } ?: origin
                if (from != null) {
                    val planner = remember(network, reference?.lineTimes) { TripPlanner(network, reference?.lineTimes.orEmpty()) }
                    val way = remember(from, destination, nowS / 60) { planner.plan(from, destination, nowS) }
                    if (way != null) {
                        RoutePlanView(way, network, nowS, tracked = way.metroPart { network.lineById[it]?.mode == TransitMode.METRO }?.rides.orEmpty())
                        // The map of a mixed way sits under the suggested route.
                        WayPanel(way, network, from, destination)
                    }
                }
            }
            OutlinedButton(onClick = { confirmCancel(vm::cancelTrip) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.trip_cancel)) }
            return@Column
        }

        // Each end: a station, the user's position, or a place from a copied link. The rest of the
        // screen follows: metro station to metro station keeps the tracked trip; anything else is
        // planned over metro, BRT and walking together.
        PlaceField(
            stringResource(R.string.trip_destination), destination, network, stringResource(R.string.trip_choose),
            onPick = { vm.setDestination(it); destinationMessage = null },
            pins = settings.pinnedDestinations,
            onPinsChange = { list -> vm.updateSettings { it.copy(pinnedDestinations = list) } },
            message = destinationMessage,
        )
        PlaceField(
            stringResource(if (canTrack) R.string.trip_origin else R.string.trip_origin_required), origin, network, stringResource(if (canTrack) R.string.trip_origin_auto else R.string.trip_choose),
            onPick = { vm.setOrigin(it); originMessage = null },
            onMyLocation = {
                gate(PermissionNeed.LOCATION) {
                    scope.launch {
                        val last = state.gps?.takeIf { System.currentTimeMillis() - it.timeMillis <= 120_000 && it.accuracyM <= 150f }
                        val fix = last ?: currentFix(context)
                        if (fix == null) originMessage = noLocation
                        else { vm.setOrigin(pointPlace(network, LinkResult.Found(fix.lat, fix.lon, here), here, near)); originMessage = null }
                    }
                }
            },
            pins = settings.pinnedOrigins,
            onPinsChange = { list -> vm.updateSettings { it.copy(pinnedOrigins = list) } },
            message = originMessage,
        )

        val destId = destination?.stationId
        val originId = origin?.stationId
        val metroOnly = isMetroOnly(network, origin, destination)
        if (!metroOnly) {
            // BRT, a free place, or both: plan over metro, BRT and walking, from the nearest stops.
            val from = origin ?: state.estimate.stationId?.let { id -> network.stationById[id]?.let(::placeOfStation) }
            if (from == null) {
                Banner(stringResource(R.string.trip_need_origin))
            } else {
                val planner = remember(network, reference?.lineTimes) { TripPlanner(network, reference?.lineTimes.orEmpty()) }
                val way = remember(from, destination, nowS / 60) { destination?.let { planner.plan(from, it, nowS) } }
                if (way == null) Banner(stringResource(R.string.trip_no_route), MaterialTheme.colorScheme.errorContainer)
                else {
                    val metroPartOfWay = way.metroPart { network.lineById[it]?.mode == TransitMode.METRO }
                    RoutePlanView(way, network, nowS, tracked = metroPartOfWay?.rides.orEmpty())
                    WayPanel(way, network, from, destination ?: from)
                    // Searching and alerts are for the metro only: start them for the metro part of the way (every metro
                    // ride that follows without a walk or a bus between, so a change of line does not end it early).
                    val metroPart = way.metroPart { network.lineById[it]?.mode == TransitMode.METRO }
                    if (metroPart != null) {
                        val startName = network.stationById[metroPart.from]?.nameFa.orEmpty()
                        val endName = network.stationById[metroPart.to]?.nameFa.orEmpty()
                        val askTitle = stringResource(R.string.trip_metro_part_ask_title)
                        val askText = stringResource(R.string.trip_metro_part_ask_text, startName, endName)
                        if (canTrack) {
                            Button(
                                // Only the metro part is followed: the person is told so, with the stations, before it starts.
                                onClick = { confirmMetroPart(askTitle, askText) { gate(PermissionNeed.TRIP) { vm.startTrip(metroPart.to, metroPart.from) } } },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                            ) { Text(stringResource(R.string.trip_start_metro_part_range, startName, endName)) }
                            Banner(stringResource(R.string.trip_metro_part_hint))
                        } else Banner(stringResource(R.string.trip_pro_only))
                    }
                }
            }
            return@Column
        }

        if (canTrack) SectionCard(stringResource(R.string.trip_alarm_before)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val options = 0..2
                options.forEachIndexed { index, n ->
                    SegmentedButton(
                        selected = settings.alarmStopsBefore == n,
                        onClick = { vm.updateSettings { it.copy(alarmStopsBefore = n) } },
                        shape = SegmentedButtonDefaults.itemShape(index, options.count()),
                        // The chosen warning is yellow, so it reads at a glance.
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MetroYellow, activeContentColor = BoardInk,
                        ),
                    ) {
                        Text(if (n == 0) stringResource(R.string.trip_alarm_at_destination)
                        else stringResource(R.string.trip_alarm_n_before, persianDigits(n)))
                    }
                }
            }
        }

        val start = originId ?: state.estimate.stationId
        val dest = destId
        val brtDest = dest?.let(network::isBrtStation) == true
        val plan = remember(start, dest, network) {
            if (start != null && dest != null) network.plan(start, dest) else null
        }
        Button(
            onClick = {
                dest?.let { d -> gate(PermissionNeed.TRIP) { vm.startTrip(d, originId) } }
                // The origin is for this start only; left in the form it pulled a later trip
                // (restarted mid-ride) back to the old origin (Ahang -> Azadegan, Nov 2026).
                vm.setOrigin(null)
            },
            // Tracking is for the metro: a BRT trip shows its estimate only.
            enabled = canTrack && dest != null && !brtDest,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(stringResource(R.string.trip_start)) }
        if (!canTrack) Banner(stringResource(R.string.trip_pro_only))
        // Without the live detection nobody tells us where the ride starts: the planner asks for it.
        if (!canTrack && dest != null && originId == null) Banner(stringResource(R.string.trip_need_origin))
        if (brtDest) Banner(stringResource(R.string.trip_brt_no_tracking))
        if (dest != null && start != null) {
            if (plan == null) Banner(stringResource(R.string.trip_no_route), MaterialTheme.colorScheme.errorContainer)
            else {
                // Leaving now: when would we arrive, and how does the route go?
                val journey = remember(plan, nowS / 60, advisor) { advisor?.journey(plan, null, nowS, TehranClock.dayType(now)) }
                val times = remember(plan, journey, nowS / 15) { JourneyTimes.of(network, plan, journey, nowS) }
                JourneyHero(times, network, dest, null, null)
                if (summary) JourneySummary(times, network) else JourneyTimeline(times, network, currentId = null)
                RouteModeButton(summary) { summary = !summary }
            }
        }

    }
}

/** Metro station to metro station (or no destination yet): the tracked trip. Anything else is planned over metro, BRT and walking. */
internal fun isMetroOnly(network: MetroNetwork, origin: Place?, destination: Place?): Boolean {
    val destId = destination?.stationId
    val originId = origin?.stationId
    return destination == null ||
        (destId != null && !network.isBrtStation(destId) && (origin == null || (originId != null && !network.isBrtStation(originId))))
}
