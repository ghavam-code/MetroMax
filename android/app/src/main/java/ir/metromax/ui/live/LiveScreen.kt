package ir.metromax.ui.live

import ir.metromax.ui.trip.TripHeading
import ir.metromax.ui.trip.MixedJourney
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.engine.TransferGuide
import ir.metromax.model.RecentFix
import ir.metromax.planner.Place
import ir.metromax.profile.access
import ir.metromax.tracking.contract.TrackingProblem
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.permissions.rememberPermissionGate
import ir.metromax.ui.components.rememberConfirm
import ir.metromax.ui.map.StationFocus
import ir.metromax.ui.trip.placeOfStation

@Composable
fun LiveScreen(vm: MainViewModel, onOpenTrip: () -> Unit = {}) {
    val reference by vm.reference.collectAsStateWithLifecycle()
    val tracked by vm.tracking.collectAsStateWithLifecycle()
    val advisor by vm.advisor.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val searchSettings by vm.settings.collectAsStateWithLifecycle()
    val discoveryGuide by vm.guide.collectAsStateWithLifecycle()
    val guided by vm.guidedWay.collectAsStateWithLifecycle()
    val offlineCity by vm.offlineTripCity.collectAsStateWithLifecycle()
    val offlineRoute by vm.offlineRoute.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val offline = offlineCity != null && offlineCity == reference?.city
    val state = if (offline) TrackingState() else tracked
    val here = stringResource(R.string.place_here)
    val network = reference?.network
    val gate = rememberPermissionGate()
    // A stray touch must not end the ride: cancelling asks first.
    val confirmCancel = rememberConfirm(
        R.string.confirm_cancel_title,
        R.string.confirm_cancel_text,
        R.string.confirm_cancel_yes
    )
    var infoOpen by rememberSaveable(state.trackingOn) { mutableStateOf(true) }
    var focus by remember(reference?.city) { mutableStateOf<StationFocus?>(null) }
    var offlineSummary by rememberSaveable { mutableStateOf(false) }
    val offlineWay = offlineRoute?.takeIf { it.matches(places.origin, places.destination) }?.way

    // The map fills the screen; the station sign, the warnings and the transfer guide float over its
    // top, and everything else (trip, timetable, notes, details) slides up from the bottom.
    Box(Modifier.fillMaxSize()) {
        reference?.let { ref ->
            androidx.compose.runtime.key(ref.city) {
                LiveMap(
                    state,
                    ref.network,
                    ref.metro,
                    ref.brt,
                    ref.timetable.takeUnless { offline },
                    advisor.takeUnless { offline },
                    ref.mapPlane,
                    pro = ir.metromax.profile.AccessPolicy.allows(
                        profile.access(),
                        ir.metromax.profile.Feature.LIVE_TRAINS
                    ),
                    closed = ref.closed,
                    // With a position of the phone's own the way is shown first (from here, walk included), in the trip section.
                    onSetDestination = { dest, fix ->
                        val station = ref.network.stationById[dest]
                        if (station != null) {
                            vm.setDestination(placeOfStation(station))
                            vm.setOrigin(fix?.takeIf {
                                RecentFix.usableOrigin(
                                    it,
                                    ref.city.map,
                                    System.currentTimeMillis()
                                )
                            }?.let {
                                Place(here, it.lat, it.lon)
                            })
                            onOpenTrip()
                        }
                    },
                    guided = if (offline) offlineWay else guided,
                    offline = offline,
                    modifier = Modifier.fillMaxSize(),
                    focus = focus,
                    guide = discoveryGuide,
                )
            }
        }
        Column(
            // Scrolls when the sign, the warnings and the transfer guide are taller than the screen (a large font on a
            // small phone); otherwise it only covers its own height and the map stays free to pan.
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!offline && !state.trackingOn && network != null) {
                reference?.let { ref ->
                    MapStationSearch(network, ref.mapPlane, discoveryGuide, searchSettings) { id ->
                        focus = StationFocus(id, System.nanoTime())
                    }
                }
            }
            if (offline) {
                if (offlineWay != null && network != null) {
                    ir.metromax.ui.trip.OfflineTripStart(vm, network, offlineWay)
                } else {
                    Button(onClick = onOpenTrip) { Text(stringResource(R.string.tab_trip)) }
                }
            } else ir.metromax.ui.trip.RouteSearchStatus(vm)
            if (!offline && reference?.knowledge?.isEmpty == true) {
                Banner(stringResource(R.string.no_cell_data_banner))
            }
            if (state.trackingOn && state.problem == TrackingProblem.LOCATION_OFF) {
                Banner(
                    stringResource(R.string.warn_location_off_text),
                    MaterialTheme.colorScheme.errorContainer
                )
            }
            // A BRT ride follows the GPS alone: a disturbed receiver is said, without a sound.
            if (state.trackingOn && state.problem == TrackingProblem.GPS_POOR) {
                Banner(stringResource(R.string.warn_gps_poor))
            }
            // Airplane mode only: no signal in a tunnel is normal and shows nothing.
            if (state.trackingOn && state.problem == TrackingProblem.AIRPLANE) {
                Banner(
                    stringResource(R.string.warn_airplane_text),
                    MaterialTheme.colorScheme.errorContainer
                )
            }
            if (state.alarmRinging) {
                Banner(
                    stringResource(R.string.alarm_ringing),
                    MaterialTheme.colorScheme.errorContainer
                ) {
                    Button(onClick = vm::stopAlarm) {
                        Icon(Icons.Default.AlarmOff, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_stop_alarm))
                    }
                }
            }
            // Folded: only a small button to open the board again (open, its fold arrow is on the board itself).
            if (state.trackingOn && network != null && !infoOpen) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    SmallFloatingActionButton(onClick = { infoOpen = true }) {
                        Icon(Icons.Default.ExpandMore, stringResource(R.string.live_toggle_info))
                    }
                }
            }
            if (state.trackingOn && network != null && infoOpen) {
                StationBoard(
                    state, network, onStart = onOpenTrip, compact = true,
                    onCollapse = { infoOpen = false })
                // No questions while tracking: the station is shown here and notified, never asked.
                state.estimate.trip?.takeIf { state.trackingOn }?.let { trip ->
                    val originId = trip.plan.firstOrNull()?.stationId
                    val next = trip.plan.getOrNull(1)
                    if (originId != null && originId == state.estimate.stationId && next != null &&
                        (trip.trip.originId == originId || trip.stopsLeft == trip.totalStops)
                    ) {
                        val route = network.routes.firstOrNull {
                            it.lineId == next.lineId &&
                                    it.stationIds.zipWithNext().contains(originId to next.stationId)
                        }
                        val line = network.lineById[next.lineId]
                        val towards = route?.stopIds?.lastOrNull()?.let(network.stationById::get)
                        if (line != null && towards != null) {
                            Banner(
                                stringResource(
                                    R.string.ride_board_line_towards,
                                    line.nameFa,
                                    towards.nameFa
                                )
                            )
                            val now by ir.metromax.ui.components.rememberNow(15_000)
                            val days = ir.metromax.schedule.ServiceDays.at(now)
                            val departure = remember(reference, originId, route.id, days) {
                                reference?.timetable?.let {
                                    ir.metromax.schedule.TerminalDepartures.next(
                                        it,
                                        days
                                    )
                                }
                                    ?.firstOrNull { it.stationId == originId && it.routeId == route.id }
                            }
                            if (departure != null) Text(
                                stringResource(
                                    R.string.ride_depart_from,
                                    network.stationById.getValue(originId).nameFa,
                                    ir.metromax.util.format.persianDigits(
                                        ir.metromax.schedule.TehranClock.hhmm(
                                            departure.departS
                                        )
                                    )
                                )
                            )
                        }
                    }
                    TransferGuide.next(network, trip.plan)?.let { t ->
                        val here = state.estimate.stationId == t.stationId
                        val until = trip.plan.indexOfFirst { it.stationId == t.stationId }
                            .takeIf { it > 0 }?.let { i ->
                                trip.plan.subList(1, i + 1)
                                    .count { network.isStop(it.lineId, it.stationId) }
                            }
                        TransferCard(t, network, here, until, walking = state.walk.walking)
                    }
                }
            }
        }
        if (network != null && hasTripPanel(
                offline, offlineWay != null, state.mixedRoute != null || state.estimate.trip != null, state.schedule != null,
                state.trackingOn && state.passedStationIds.any { it in network.stationById },
            )
        ) {
            var sheetOpen by rememberSaveable { mutableStateOf(false) }
            // Back closes the sheet first.
            BackHandler(enabled = sheetOpen) { sheetOpen = false }
            if (sheetOpen) {
                Surface(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.62f),
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                ) {
                    Column(
                        Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 72.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (offline && offlineWay != null) {
                            val now by ir.metromax.ui.components.rememberNow(15_000)
                            val route = ir.metromax.ui.trip.RouteView(
                                now,
                                ir.metromax.schedule.TehranClock.secondOfDay(now),
                                offlineSummary,
                            ) { offlineSummary = !offlineSummary }
                            ir.metromax.ui.trip.OfflineJourney(offlineWay, network, route)
                        } else {
                            state.mixedRoute?.let { route ->
                                TripHeading(network.stationById[route.destination]?.nameFa.orEmpty()) { confirmCancel(vm::cancelTrip) }
                                MixedJourney(route, network, guided, state.estimate.stationId, summary = false)
                                Text(stringResource(R.string.trip_active_segment, network.stationById[route.legs[route.active].toId]?.nameFa.orEmpty()))
                            }
                            state.estimate.trip?.let { TripSummary(it, network, state.schedule?.journey, onCancel = { confirmCancel(vm::cancelTrip) }) }
                            state.schedule?.let { info ->
                                ScheduleCard(
                                    info,
                                    network,
                                    state.estimate.trip?.trip?.destinationId
                                )
                                if (info.train == null) {
                                    DeparturesCard(
                                        info.departuresHere,
                                        info.nowS,
                                        network,
                                        stringResource(R.string.sched_departures)
                                    )
                                }
                            }
                            if (state.trackingOn) {
                                PassedCard(state.passedStationIds, network)
                            }
                        }
                    }
                }
            }
            // After the sheet, so it is drawn above it: the same button opens and closes it.
            SmallFloatingActionButton(
                onClick = { sheetOpen = !sheetOpen },
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
            ) { Icon(if (sheetOpen) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp, stringResource(R.string.live_toggle_info)) }
        }
    }
}
