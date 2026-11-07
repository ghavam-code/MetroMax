package ir.metroyab.ui.live

import androidx.activity.compose.BackHandler
import ir.metroyab.ui.map.rememberBaseMap
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import ir.metroyab.ui.components.PermissionNeed
import ir.metroyab.ui.components.rememberPermissionGate
import androidx.compose.runtime.LaunchedEffect
import ir.metroyab.model.TransitMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.ui.components.rememberNow
import ir.metroyab.data.journal.MarkKind
import ir.metroyab.engine.CellKnowledge
import ir.metroyab.engine.TransferGuide
import ir.metroyab.engine.TripProgress
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.MotionState
import ir.metroyab.tracking.TrackingProblem
import ir.metroyab.tracking.TrackingState
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.Banner
import ir.metroyab.ui.components.LineBadges
import ir.metroyab.ui.components.PermissionsPanel
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.components.SectionTitle
import ir.metroyab.ui.components.StationPickerField
import ir.metroyab.ui.format.percent
import ir.metroyab.schedule.ScheduleAdvisor
import ir.metroyab.schedule.TehranClock
import ir.metroyab.schedule.Timetable
import ir.metroyab.ui.map.MapGeometry
import ir.metroyab.schedule.JourneyEta
import ir.metroyab.ui.trip.JourneyHero
import ir.metroyab.ui.trip.JourneyTimes
import ir.metroyab.ui.map.MetroMap
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.theme.lineColor
import kotlinx.coroutines.delay

@Composable
fun LiveScreen(vm: MainViewModel) {
    val reference by vm.reference.collectAsStateWithLifecycle()
    val state by vm.tracking.collectAsStateWithLifecycle()
    val advisor by vm.advisor.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val network = reference?.network
    val gate = rememberPermissionGate()
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    // The station sign and the line-change guide at the top can be folded away to see more of the map.
    var infoOpen by rememberSaveable { mutableStateOf(true) }

    // The map fills the screen; the station sign, the warnings and the transfer guide float over its
    // top, and everything else (trip, timetable, notes, details) slides up from the bottom.
    Box(Modifier.fillMaxSize()) {
        if (network != null) {
            LiveMap(
                state, network, reference?.metro ?: network, reference?.brt, reference?.timetable, advisor, pro = profile.isPro(),
                onSetDestination = { dest -> gate(PermissionNeed.TRIP) { vm.startTrip(dest, null) } },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (reference?.knowledge?.isEmpty == true) {
                Banner(stringResource(R.string.no_cell_data_banner))
            }
            if (state.trackingOn && state.problem == TrackingProblem.LOCATION_OFF) {
                Banner(stringResource(R.string.warn_location_off_text), MaterialTheme.colorScheme.errorContainer)
            }
            if (state.trackingOn && state.problem == TrackingProblem.NO_CELLS) {
                Banner(stringResource(R.string.no_cells_banner), MaterialTheme.colorScheme.errorContainer)
            }
            if (state.alarmRinging) {
                Banner(stringResource(R.string.alarm_ringing), MaterialTheme.colorScheme.errorContainer) {
                    Button(onClick = vm::stopAlarm) {
                        Icon(Icons.Default.AlarmOff, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_stop_alarm))
                    }
                }
            }
            if (network != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    SmallFloatingActionButton(onClick = { infoOpen = !infoOpen }) {
                        Icon(if (infoOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, stringResource(R.string.live_toggle_info))
                    }
                }
            }
            if (network != null && infoOpen) {
                StationBoard(state, network, onStart = { gate(PermissionNeed.TRACKING) { vm.startTracking() } }, onStop = vm::stopTracking, compact = true)
                // No questions while tracking: the station is shown here and notified, never asked.
                state.estimate.trip?.takeIf { state.trackingOn }?.let { trip ->
                    TransferGuide.next(network, trip.plan)?.let { t ->
                        val here = state.estimate.stationId == t.stationId
                        val until = trip.plan.indexOfFirst { it.stationId == t.stationId }
                            .takeIf { it > 0 }?.let { i -> trip.plan.subList(1, i + 1).count { network.isStop(it.lineId, it.stationId) } }
                        TransferCard(t, network, state.schedule?.journey, here, until, walking = state.walk.walking)
                    }
                }
            }
        }
        if (network != null) {
            // Back closes the sheet first.
            BackHandler(enabled = sheetOpen) { sheetOpen = false }
            if (sheetOpen) {
                Surface(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.62f),
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp, shadowElevation = 8.dp,
                ) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 72.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        state.estimate.trip?.let { TripSummary(it, network, state.schedule?.journey, onCancel = vm::cancelTrip) }
                        state.schedule?.let { info ->
                            ScheduleCard(info, network, state.estimate.trip?.trip?.destinationId)
                            if (info.train == null) {
                                DeparturesCard(info.departuresHere, info.nowS, network, stringResource(R.string.sched_departures))
                            }
                        }
                        if (state.trackingOn) {
                            PassedCard(state.passedStationIds, network)
                        } else if (state.estimate.trip == null && state.schedule == null) {
                            Text(stringResource(R.string.live_sheet_empty), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            // After the sheet, so it is drawn above it: the same button opens and closes it.
            SmallFloatingActionButton(
                onClick = { sheetOpen = !sheetOpen },
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
            ) { Icon(if (sheetOpen) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp, null) }
        }
    }
}

@Composable
private fun LiveMap(
    state: TrackingState, all: MetroNetwork, metro: MetroNetwork, brt: MetroNetwork?, timetable: Timetable?, advisor: ScheduleAdvisor?,
    pro: Boolean, onSetDestination: (Int) -> Unit, modifier: Modifier = Modifier,
) {
    // Four maps, three switches: 1 the plain metro map (only when nothing else is on), 2 the real metro
    // with its true bends (M with B or the city), 3 the real BRT (B), 4 the Tehran city map (map button).
    val hasBrt = all.lines.size != metro.lines.size
    var metroOn by rememberSaveable { mutableStateOf(true) }
    var brtWanted by rememberSaveable { mutableStateOf(false) }
    var cityOn by rememberSaveable { mutableStateOf(false) }
    var trainsOn by rememberSaveable { mutableStateOf(false) }
    // The GPS found a BRT stop: show the BRT layer, with the stop's pulsing dot.
    val atBrtStop = state.brtStopId != null
    LaunchedEffect(atBrtStop) { if (atBrtStop) brtWanted = true }
    val brtOn = hasBrt && brtWanted
    // At least one layer stays on: when the last goes off, the metro comes back.
    fun settle() { if (!metroOn && !brtOn && !cityOn) metroOn = true }
    // The plain map is gone: it is always the real metro (true bends); the street map is the optional layer.
    val realMap = true
    val baseMap by rememberBaseMap(enabled = cityOn)
    val brtOnly = brt
    val network = when {
        metroOn && brtOn -> all
        brtOn && brtOnly != null -> brtOnly
        else -> metro
    }
    val geometry = remember(network, realMap) { MapGeometry(network, realMap) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val trip = state.estimate.trip
    val path = remember(trip) { trip?.plan?.mapTo(HashSet()) { it.stationId }.orEmpty() }
    val estimate = state.estimate
    // On a train: we arrived here from the previous station and keep going. Not at the trip's
    // line change or its destination, where the user gets off.
    val transferAt = remember(trip) { trip?.let { TransferGuide.next(network, it.plan)?.stationId } }
    val riding = state.trackingOn && estimate.previousStationId != null && estimate.travelRouteId != null &&
        estimate.stationId != transferAt && estimate.stationId != trip?.trip?.destinationId
    val passed = remember(state.passedStationIds) { state.passedStationIds.toSet() }
    // Every scan brings new but often equal objects; remember(x) { x } keeps the first equal
    // one, so the map sees the same instance and skips (no full redraw every few seconds).
    val mapView = MapGeometry.mapView(estimate)
    val mapEstimate = remember(mapView) { mapView }
    val ownTrain = remember(state.schedule?.train) { state.schedule?.train }
    var trainsLocked by remember { mutableStateOf(false) }

    // The GPS dot: the user's own position on the city map (also outside the metro, for two minutes
    // after the last fix), the BRT stop it is at on the schematic one.
    val fix = state.gps
    val fixFresh = fix != null && System.currentTimeMillis() - fix.timeMillis <= GPS_SHOWN_MS && fix.accuracyM <= GPS_MAX_ACCURACY_M
    val gpsPoint: Offset? = when {
        !state.trackingOn -> null
        state.brtStopId != null && geometry.points.containsKey(state.brtStopId) -> state.brtStopId?.let { geometry.points[it] }
        fixFresh -> MapGeometry.project(fix!!.lat, fix.lon)
        else -> null
    }

    Box(modifier) {
        MetroMap(
            network = network,
            geometry = geometry,
            estimate = mapEstimate,
            riding = riding,
            destinationId = trip?.trip?.destinationId,
            pathStations = path,
            selectedStationId = selected,
            onStationTap = { selected = it.takeIf { metroOn || brtOn } },
            modifier = Modifier.fillMaxSize(),
            timetable = timetable,
            ownTrain = ownTrain,
            liveTrainsAllowed = pro,
            onTrainsLocked = { trainsLocked = true },
            passedStations = passed,
            gpsPoint = gpsPoint,
            baseMap = baseMap,
            geographicStyle = cityOn,
            onToggleStyle = { cityOn = !cityOn; settle() },
            brtShown = if (hasBrt) brtOn else null,
            onToggleBrt = { brtWanted = !brtWanted; settle() },
            metroShown = metroOn,
            hideNetwork = !metroOn && !brtOn,
            // Trains and the metro layer go together: no metro, no trains; trains asked for, metro on.
            onToggleMetro = { metroOn = !metroOn; if (!metroOn) trainsOn = false; settle() },
            trainsOn = trainsOn,
            onTrainsToggle = { trainsOn = !trainsOn; if (trainsOn) metroOn = true },
        )
        if (trainsLocked) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 120.dp, start = 10.dp, end = 10.dp)) {
                Banner(stringResource(R.string.pro_live_trains_locked))
            }
        }
        // A tapped station: its name, lines, "set as destination" and the next trains - over the bottom of the map.
        val station = selected?.let { network.stationById[it] }
        if (station != null) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 340.dp)
                    .padding(start = 8.dp, end = 8.dp, bottom = 72.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(station.nameFa, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(station.nameEn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LineBadges(network.linesOf(station.id), 26)
                    }
                    // Tracking is for the metro: a BRT stop cannot be a trip's destination.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        if (!network.isBrtStation(station.id)) {
                            Button(onClick = { onSetDestination(station.id); selected = null }) {
                                Text(stringResource(R.string.map_set_destination))
                            }
                        }
                        OutlinedButton(onClick = { selected = null }) { Text(stringResource(R.string.map_close)) }
                    }
                }
                // Next trains at the tapped station (from the timetable, also without tracking).
                // A ticking clock keeps the "arriving in N min" counts falling while the station is open.
                if (advisor != null && !network.isBrtStation(station.id)) {
                    val now by rememberNow(5_000)
                    val nowS = TehranClock.secondOfDay(now)
                    val departures = remember(station.id, nowS / 15) { advisor.departuresAt(station.id, nowS, TehranClock.dayType(now)) }
                    DeparturesCard(departures, nowS, network, stringResource(R.string.sched_departures))
                }
            }
        }
    }
}

/** The GPS dot stays on the map this long after the last fix; a rougher fix is not shown at all. */
private const val GPS_SHOWN_MS = 120_000L
private const val GPS_MAX_ACCURACY_M = 150f

@Composable
private fun LabeledName(label: String, name: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(name, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ConfirmCard(stationName: String, onYes: () -> Unit, onNo: () -> Unit) {
    Banner(stringResource(R.string.confirm_question, stationName), MaterialTheme.colorScheme.secondaryContainer) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onYes) { Text(stringResource(R.string.yes)) }
            OutlinedButton(onClick = onNo) { Text(stringResource(R.string.no)) }
        }
    }
}

/** The trip at a glance: minutes left, arrival time, progress by line (details in the trip tab). */
@Composable
private fun TripSummary(trip: TripProgress, network: MetroNetwork, journey: JourneyEta?, onCancel: () -> Unit) {
    if (trip.plan.size < 2) {
        SectionCard(stringResource(R.string.trip_to, network.stationById[trip.trip.destinationId]?.nameFa.orEmpty())) {
            Text(stringResource(R.string.waiting_first_station))
            OutlinedButton(onClick = onCancel, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.trip_cancel)) }
        }
        return
    }
    val now by rememberNow(15_000)
    val nowS = TehranClock.secondOfDay(now)
    val times = remember(trip.plan, journey, nowS / 15) { JourneyTimes.of(network, trip.plan, journey, nowS) }
    JourneyHero(times, network, trip.trip.destinationId, trip.totalStops, trip.stopsLeft)
    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.trip_cancel)) }
}

/** Technical details, folded away: the "is this right?" question and what each SIM hears. */
@Composable
private fun DetailsCard(state: TrackingState, knowledge: CellKnowledge?) {
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.live_details), Modifier.weight(1f))
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
        }
        if (!open) return@SectionCard
        Spacer(Modifier.height(8.dp))
        knowledge?.let { RadioLines(state, it) }
    }
}

@Composable
private fun RadioLines(state: TrackingState, knowledge: CellKnowledge) {
    val snapshot = state.snapshot ?: return
    Column(Modifier.padding(top = 8.dp)) {
        snapshot.cells.groupBy { it.slot }.toSortedMap().forEach { (slot, cells) ->
            val name = snapshot.sims.firstOrNull { it.slot == slot }?.name
                ?: stringResource(R.string.survey_sim, persianDigits(slot + 1))
            val known = cells.count { knowledge.stationsFor(it).isNotEmpty() }
            Text(
                stringResource(R.string.sim_summary, name, persianDigits(cells.size), persianDigits(known)),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
