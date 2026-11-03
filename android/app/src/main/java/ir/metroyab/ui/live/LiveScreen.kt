package ir.metroyab.ui.live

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.data.journal.MarkKind
import ir.metroyab.engine.CellKnowledge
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
import ir.metroyab.ui.components.StationPickerField
import ir.metroyab.ui.format.percent
import ir.metroyab.schedule.ScheduleAdvisor
import ir.metroyab.schedule.TehranClock
import ir.metroyab.schedule.Timetable
import ir.metroyab.ui.map.MapGeometry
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

        // Above the map: once the map fills the screen, swipes pan the map, not the page.
        TrackingButton(state.running, onStart = { vm.startTracking() }, onStop = vm::stopTracking)

        if (network != null) {
            StationCard(state, network)
            state.schedule?.let { info ->
                ScheduleCard(info, network, state.estimate.trip?.trip?.destinationId)
                if (info.train == null) {
                    DeparturesCard(info.departuresHere, info.nowS, network, stringResource(R.string.sched_departures))
                }
            }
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
            if (state.running) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.feedback_toggle), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Switch(checked = settings.askFeedback, onCheckedChange = { v -> vm.updateSettings { it.copy(askFeedback = v) } })
                    }
                    Text(stringResource(R.string.feedback_toggle_desc), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            LiveMap(state, network, reference?.timetable, advisor, onSetDestination = { vm.startTrip(it, null) })
            state.estimate.confirmStationId?.takeIf { state.running }?.let { id ->
                network.stationById[id]?.let { station ->
                    ConfirmCard(station.nameFa,
                        onYes = { vm.mark(id, MarkKind.CONFIRM_YES) },
                        onNo = { vm.mark(id, MarkKind.CONFIRM_NO) })
                }
            }
            state.estimate.trip?.let { TripSummary(it, network, onCancel = vm::cancelTrip) }
            if (state.running) reference?.knowledge?.let { RadioSummary(state, it) }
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
private fun StationCard(state: TrackingState, network: MetroNetwork) {
    val estimate = state.estimate
    val station = estimate.stationId?.let { network.stationById[it] }
    val lines = station?.let { network.linesOf(it.id) }.orEmpty()
    val container = lines.firstOrNull()?.let { lineColor(it.color).copy(alpha = 0.15f) }
        ?: MaterialTheme.colorScheme.surfaceVariant

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = container)) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.current_station), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                text = when {
                    !state.running -> stringResource(R.string.tracking_off)
                    station != null -> station.nameFa
                    else -> stringResource(R.string.live_searching)
                },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            if (lines.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                LineBadges(lines, 30)
            }
            if (state.running) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { estimate.probability.toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = {}, label = { Text(stringResource(R.string.confidence, percent(estimate.probability))) })
                    MotionChip(state.motion.state)
                }
            }
            val next = estimate.nextStationId?.let { network.stationById[it] }
            val previous = estimate.previousStationId?.let { network.stationById[it] }
            if (next != null || previous != null) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    LabeledName(stringResource(R.string.previous_station), previous?.nameFa ?: "—")
                    LabeledName(stringResource(R.string.next_station), next?.nameFa ?: "—")
                }
            }
            if (state.running && station == null && estimate.candidates.isNotEmpty() && estimate.candidates[0].probability > 0.05) {
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.candidates), style = MaterialTheme.typography.labelMedium)
                estimate.candidates.forEach { c ->
                    network.stationById[c.stationId]?.let {
                        Text("${it.nameFa}  ${percent(c.probability)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveMap(
    state: TrackingState, network: MetroNetwork, timetable: Timetable?, advisor: ScheduleAdvisor?,
    onSetDestination: (Int) -> Unit,
) {
    val geometry = remember(network) { MapGeometry(network) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val trip = state.estimate.trip
    val path = remember(trip) { trip?.plan?.mapTo(HashSet()) { it.stationId }.orEmpty() }

    Card(Modifier.fillMaxWidth().height(440.dp)) {
        MetroMap(
            network = network,
            geometry = geometry,
            estimate = state.estimate,
            motionSinceMillis = state.motion.sinceMillis,
            destinationId = trip?.trip?.destinationId,
            pathStations = path,
            selectedStationId = selected,
            onStationTap = { selected = it },
            modifier = Modifier.fillMaxSize(),
            timetable = timetable,
            ownTrain = state.schedule?.train?.train,
        )
    }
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
        val now by produceState(System.currentTimeMillis()) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1_000)
            }
        }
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
private fun MotionChip(motion: MotionState) {
    val (icon, label) = when (motion) {
        MotionState.MOVING -> Icons.Default.Train to R.string.motion_moving
        MotionState.STILL -> Icons.Default.PauseCircle to R.string.motion_still
        MotionState.UNKNOWN -> Icons.AutoMirrored.Filled.DirectionsWalk to R.string.motion_unknown
    }
    AssistChip(onClick = {}, label = { Text(stringResource(label)) }, leadingIcon = { Icon(icon, null) })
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

@Composable
private fun TripSummary(trip: TripProgress, network: MetroNetwork, onCancel: () -> Unit) {
    val dest = network.stationById[trip.trip.destinationId]?.nameFa.orEmpty()
    SectionCard(stringResource(R.string.trip_to, dest)) {
        val left = trip.stopsLeft
        Text(
            if (left == null) stringResource(R.string.waiting_first_station)
            else stringResource(R.string.stops_left, persianDigits(left)),
            style = MaterialTheme.typography.titleMedium,
        )
        trip.nextTransferStationId?.let { id ->
            network.stationById[id]?.let { Text(stringResource(R.string.transfer_at, it.nameFa)) }
        }
        val total = trip.totalStops
        if (total != null && left != null && total > 0) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { (total - left).toFloat() / total }, modifier = Modifier.fillMaxWidth())
        }
        OutlinedButton(onClick = onCancel, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.trip_cancel)) }
    }
}

@Composable
private fun RadioSummary(state: TrackingState, knowledge: CellKnowledge) {
    val snapshot = state.snapshot ?: return
    SectionCard {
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

@Composable
private fun TrackingButton(running: Boolean, onStart: () -> Unit, onStop: () -> Unit) {
    if (running) {
        OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Icon(Icons.Default.Stop, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.stop_tracking))
        }
    } else {
        Button(
            onClick = onStart, modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(),
        ) {
            Icon(Icons.Default.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.start_tracking))
        }
    }
}
