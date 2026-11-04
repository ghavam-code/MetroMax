package ir.metroyab.ui.live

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
    val settings by vm.settings.collectAsStateWithLifecycle()
    val advisor by vm.advisor.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val network = reference?.network
    var correcting by rememberSaveable { mutableStateOf<Int?>(null) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PermissionsPanel(showAll = false)

        if (reference?.knowledge?.isEmpty == true) {
            Banner(stringResource(R.string.no_cell_data_banner))
        }
        if (state.running && state.problem == TrackingProblem.LOCATION_OFF) {
            Banner(stringResource(R.string.warn_location_off_text), MaterialTheme.colorScheme.errorContainer)
        }
        if (state.running && state.problem == TrackingProblem.NO_CELLS) {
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
            // Above the map: once the map fills the screen, swipes pan the map, not the page.
            StationBoard(state, network, onStart = { vm.startTracking() }, onStop = vm::stopTracking)
            // Questions first: they are only useful right now.
            state.pendingFeedback?.takeIf { state.running }?.let { ask ->
                network.stationById[ask.stationId]?.let { station ->
                    val line = ask.lineId?.let { network.lineById[it] }
                    val question = line?.let { stringResource(R.string.feedback_question_line, station.nameFa, it.nameFa) }
                        ?: stringResource(R.string.feedback_question, station.nameFa)
                    Banner(question, MaterialTheme.colorScheme.secondaryContainer) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.feedback(ask.stationId, true) }) { Text(stringResource(R.string.feedback_yes)) }
                            OutlinedButton(onClick = { correcting = ask.stationId }) { Text(stringResource(R.string.feedback_no)) }
                        }
                    }
                }
            }
            state.estimate.confirmStationId?.takeIf { state.running }?.let { id ->
                network.stationById[id]?.let { station ->
                    ConfirmCard(station.nameFa,
                        onYes = { vm.mark(id, MarkKind.CONFIRM_YES) },
                        onNo = { vm.mark(id, MarkKind.CONFIRM_NO) })
                }
            }
            state.estimate.trip?.takeIf { state.running }?.let { trip ->
                TransferGuide.next(network, trip.plan)?.let { t ->
                    val here = state.estimate.stationId == t.stationId
                    val until = trip.plan.indexOfFirst { it.stationId == t.stationId }
                        .takeIf { it > 0 }?.let { i -> trip.plan.subList(1, i + 1).count { network.isStop(it.lineId, it.stationId) } }
                    TransferCard(t, network, state.schedule?.journey, here, until, walking = state.walk.walking)
                }
            }
            LiveMap(state, network, reference?.metro ?: network, reference?.timetable, advisor, pro = profile.isPro(),
                onSetDestination = { vm.startTrip(it, null) })
            state.estimate.trip?.let { TripSummary(it, network, state.schedule?.journey, onCancel = vm::cancelTrip) }
            state.schedule?.let { info ->
                ScheduleCard(info, network, state.estimate.trip?.trip?.destinationId)
                if (info.train == null) {
                    DeparturesCard(info.departuresHere, info.nowS, network, stringResource(R.string.sched_departures))
                }
            }
            if (state.running) {
                PassedCard(state.passedStationIds, network)
                NotesCard(state.notes, onSend = vm::note, waitSeconds = vm::noteWaitSeconds)
                DetailsCard(state, settings.askFeedback, reference?.knowledge,
                    onAskFeedback = { v -> vm.updateSettings { it.copy(askFeedback = v) } })
            }
        }
    }

    // "No" to a detected station: optionally say where we really are.
    val wrong = correcting
    if (wrong != null && network != null) {
        AlertDialog(
            onDismissRequest = { vm.feedback(wrong, false); correcting = null },
            title = { Text(stringResource(R.string.feedback_pick)) },
            text = {
                StationPickerField(stringResource(R.string.current_station), network, null, { real ->
                    vm.feedback(wrong, false, real)
                    correcting = null
                })
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { vm.feedback(wrong, false); correcting = null }) {
                    Text(stringResource(R.string.feedback_skip))
                }
            },
        )
    }
}

@Composable
private fun LiveMap(
    state: TrackingState, all: MetroNetwork, metro: MetroNetwork, timetable: Timetable?, advisor: ScheduleAdvisor?,
    pro: Boolean, onSetDestination: (Int) -> Unit,
) {
    // The BRT layer: off by default (the metro map stays as it was), on by itself on the BRT.
    val hasBrt = all.lines.size != metro.lines.size
    var brtWanted by rememberSaveable { mutableStateOf(false) }
    val onBrt = state.transit == TransitMode.BRT
    LaunchedEffect(onBrt) { if (onBrt) brtWanted = true }
    val network = if (hasBrt && brtWanted) all else metro
    val geometry = remember(network) { MapGeometry(network) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val trip = state.estimate.trip
    val path = remember(trip) { trip?.plan?.mapTo(HashSet()) { it.stationId }.orEmpty() }
    val estimate = state.estimate
    // On a train: we arrived here from the previous station and keep going. Not at the trip's
    // line change or its destination, where the user gets off.
    val transferAt = remember(trip) { trip?.let { TransferGuide.next(network, it.plan)?.stationId } }
    val riding = state.running && estimate.previousStationId != null && estimate.travelRouteId != null &&
        estimate.stationId != transferAt && estimate.stationId != trip?.trip?.destinationId
    val passed = remember(state.passedStationIds) { state.passedStationIds.toSet() }
    // Every scan brings new but often equal objects; remember(x) { x } keeps the first equal
    // one, so the map sees the same instance and skips (no full redraw every few seconds).
    val mapView = MapGeometry.mapView(estimate)
    val mapEstimate = remember(mapView) { mapView }
    val ownTrain = remember(state.schedule?.train) { state.schedule?.train }
    var trainsLocked by remember { mutableStateOf(false) }

    // About half the screen: room to read the map on a small phone, the board stays in view.
    val mapHeight = (LocalConfiguration.current.screenHeightDp * 0.5f).coerceIn(300f, 520f).dp
    Card(
        Modifier.fillMaxWidth().height(mapHeight),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        MetroMap(
            network = network,
            geometry = geometry,
            estimate = mapEstimate,
            riding = riding,
            destinationId = trip?.trip?.destinationId,
            pathStations = path,
            selectedStationId = selected,
            onStationTap = { selected = it },
            modifier = Modifier.fillMaxSize(),
            timetable = timetable,
            ownTrain = ownTrain,
            liveTrainsAllowed = pro,
            onTrainsLocked = { trainsLocked = true },
            passedStations = passed,
            brtShown = if (hasBrt) brtWanted else null,
            onToggleBrt = { brtWanted = !brtWanted },
        )
    }
    if (trainsLocked) Banner(stringResource(R.string.pro_live_trains_locked))
    val station = selected?.let { network.stationById[it] } ?: return
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(station.nameFa, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(station.nameEn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LineBadges(network.linesOf(station.id), 26)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            Button(onClick = { onSetDestination(station.id); selected = null }) {
                Text(stringResource(R.string.map_set_destination))
            }
            OutlinedButton(onClick = { selected = null }) { Text(stringResource(R.string.map_close)) }
        }
    }
    // Next trains at the tapped station (from the timetable, also without tracking).
    // A ticking clock keeps the "arriving in N min" counts falling while the station is open.
    if (advisor != null) {
        val now by rememberNow(5_000)
        val nowS = TehranClock.secondOfDay(now)
        val departures = remember(station.id, nowS / 15) { advisor.departuresAt(station.id, nowS, TehranClock.dayType(now)) }
        DeparturesCard(departures, nowS, network, stringResource(R.string.sched_departures))
    }
}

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
private fun DetailsCard(state: TrackingState, askFeedback: Boolean, knowledge: CellKnowledge?, onAskFeedback: (Boolean) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.live_details), Modifier.weight(1f))
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
        }
        if (!open) return@SectionCard
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.feedback_toggle), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Switch(checked = askFeedback, onCheckedChange = onAskFeedback)
        }
        Text(stringResource(R.string.feedback_toggle_desc), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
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
