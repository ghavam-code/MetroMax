package ir.metroyab.ui.survey

import ir.metroyab.ui.components.PermissionNeed
import ir.metroyab.ui.components.rememberPermissionGate
import ir.metroyab.ui.theme.StopRed
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.data.reference.ReferenceData
import ir.metroyab.model.CellObservation
import ir.metroyab.model.MotionState
import ir.metroyab.model.Rat
import ir.metroyab.tracking.TrackingState
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.Banner
import ir.metroyab.ui.components.Dropdown
import ir.metroyab.ui.components.LineBadge
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.components.StationSearchDialog
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.theme.lineColor
import java.util.Locale

@Composable
fun SurveyScreen(vm: MainViewModel) {
    val reference by vm.reference.collectAsStateWithLifecycle()
    val state by vm.tracking.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val ref = reference ?: return
    val network = ref.network

    // Everything starts empty: the user chooses the line, then the direction (which shows its
    // first station), then moves along the stations by hand. Nothing moves on by itself.
    var lineId by rememberSaveable { mutableStateOf<String?>(null) }
    var routeId by rememberSaveable { mutableStateOf<String?>(null) }
    var stationId by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    val routes = lineId?.let(network::routesOfLine).orEmpty()
    val route = routes.firstOrNull { it.id == routeId }
    val surveying = state.surveyOn
    val gate = rememberPermissionGate()
    // A bus line: the satellite receiver follows the line, so the marks get positions.
    LaunchedEffect(lineId, surveying) { if (surveying) vm.surveyLine(lineId) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(stringResource(R.string.survey_title)) {
            Text(stringResource(R.string.survey_explain), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            if (surveying) {
                // Red like every stop button; it ends the data collection only, never the tracking.
                Button(
                    onClick = vm::stopSurvey,
                    colors = ButtonDefaults.buttonColors(containerColor = StopRed, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Stop, null); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.survey_stop))
                }
            } else {
                Button(onClick = { gate(PermissionNeed.TRACKING) { vm.startSurvey() } }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.FiberManualRecord, null); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.survey_start))
                }
            }
            if (surveying) {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.survey_stats, persianDigits(state.recordedScans), persianDigits(state.marks)))
                state.lastMarkStationId?.let { id ->
                    network.stationById[id]?.let { Text(stringResource(R.string.survey_last_mark, it.nameFa)) }
                }
            }
            if (state.stalls > 0) {
                Spacer(Modifier.height(6.dp))
                Banner(stringResource(R.string.survey_stalls, persianDigits(state.stalls)), MaterialTheme.colorScheme.errorContainer)
            }
        }

        // ---- where am I: line -> direction -> station
        SectionCard {
            Dropdown(
                label = stringResource(R.string.survey_line),
                options = network.lines,
                selected = network.lines.firstOrNull { it.id == lineId },
                optionText = { line ->
                    network.terminiOf(line.id)?.let { (a, b) ->
                        resources.getString(R.string.line_with_termini, line.nameFa, a.nameFa, b.nameFa)
                    } ?: line.nameFa
                },
                onSelect = { lineId = it.id; routeId = null; stationId = null },
                leading = { LineBadge(it, 22) },
            )
            Spacer(Modifier.height(8.dp))
            if (lineId == null) {
                Text(stringResource(R.string.survey_pick_line), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Dropdown(
                    label = stringResource(R.string.survey_direction),
                    options = routes,
                    selected = route,
                    optionText = { it.nameFa },
                    // The direction's first station is shown at once.
                    onSelect = { routeId = it.id; stationId = it.stopIds.firstOrNull() },
                )
            }
        }

        val station = stationId?.let { network.stationById[it] }
        // Only stations where trains stop: those under construction are skipped.
        val stationIds = route?.stopIds.orEmpty()
        val index = stationIds.indexOf(stationId)
        val color = lineId?.let { network.lineById[it] }?.let { lineColor(it.color) }
        val previousName = stationIds.getOrNull(index - 1)?.let { network.stationById[it]?.nameFa }
        val nextName = stationIds.getOrNull(index + 1)?.let { network.stationById[it]?.nameFa }
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = (color ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.12f)),
        ) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.Top) {
                // Auto-mirrored icons: "Left" means "back" and points right in RTL. Under each arrow
                // the station it goes to, so the user always knows which way is which.
                Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = { stationIds.getOrNull(index - 1)?.let { stationId = it } }, enabled = index > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null)
                    }
                    previousName?.let { Neighbour(stringResource(R.string.survey_previous), it) }
                }
                Text(
                    station?.nameFa ?: stringResource(R.string.survey_select_station),
                    modifier = Modifier.weight(1f).padding(top = 10.dp).clickable(enabled = lineId != null) { pickerOpen = true },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = { stationIds.getOrNull(index + 1)?.let { stationId = it } },
                        enabled = index in 0 until stationIds.lastIndex) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    }
                    nextName?.let { Neighbour(stringResource(R.string.survey_next), it) }
                }
            }
        }
        Button(
            // The station stays: the user moves to the next one with the arrow, when the train gets there.
            onClick = { stationId?.let { vm.mark(it, lineId = lineId) } },
            enabled = surveying && station != null,
            modifier = Modifier.fillMaxWidth().height(64.dp),
        ) {
            Icon(Icons.Default.Place, null); Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.survey_mark, station?.nameFa.orEmpty()), style = MaterialTheme.typography.titleMedium)
        }

        CellsCard(state, ref)
        DataCard(vm, ref)
    }

    if (pickerOpen) {
        StationSearchDialog(network, onDismiss = { pickerOpen = false }, onSelect = {
            stationId = it.id
            pickerOpen = false
        })
    }
}

/** "Previous / next: name", small, under an arrow. */
@Composable
private fun Neighbour(caption: String, name: String) {
    Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
}

@Composable
private fun CellsCard(state: TrackingState, ref: ReferenceData) {
    SectionCard(stringResource(R.string.survey_cells)) {
        val motion = when (state.motion.state) {
            MotionState.MOVING -> stringResource(R.string.motion_moving)
            MotionState.STILL -> stringResource(R.string.motion_still)
            MotionState.UNKNOWN -> stringResource(R.string.motion_unknown)
        }
        val level = state.motion.level?.let { String.format(Locale.US, " (%.2f)", it) }.orEmpty()
        Text(stringResource(R.string.survey_motion, motion + level), style = MaterialTheme.typography.bodySmall)
        state.pressureHpa?.let {
            Text(stringResource(R.string.survey_pressure, String.format(Locale.US, "%.1f", it)), style = MaterialTheme.typography.bodySmall)
        }
        val snapshot = state.snapshot
        if (snapshot == null || snapshot.cells.isEmpty()) {
            Text(stringResource(R.string.survey_no_cells), Modifier.padding(top = 8.dp))
            return@SectionCard
        }
        snapshot.cells.groupBy { it.slot }.toSortedMap().forEach { (slot, cells) ->
            val sim = snapshot.sims.firstOrNull { it.slot == slot }
            Spacer(Modifier.height(10.dp))
            Text(
                (sim?.name ?: stringResource(R.string.survey_sim, persianDigits(slot + 1))) + "  (${cells.first().operator})",
                style = MaterialTheme.typography.titleSmall,
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            cells.sortedWith(compareByDescending<CellObservation> { it.registered }.thenByDescending { it.rsrp ?: -200 })
                .forEach { CellRow(it, ref) }
        }
    }
}

@Composable
private fun CellRow(cell: CellObservation, ref: ReferenceData) {
    val mapped = ref.knowledge.stationsFor(cell).maxByOrNull { it.p }
    val mappedName = mapped?.let { ref.network.stationById[it.stationId]?.nameFa }
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${cell.rat.name} • " + stringResource(if (cell.registered) R.string.survey_serving else R.string.survey_neighbor),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (cell.registered) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(1f),
            )
            Text(
                mappedName ?: stringResource(R.string.survey_unknown_cell),
                style = MaterialTheme.typography.labelMedium,
                color = if (mappedName != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Technical identifiers stay left-to-right and in Latin digits for comparison with tools.
        Text(describe(cell), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}

private fun describe(c: CellObservation): String = buildList {
    c.areaCode?.let { add((if (c.rat == Rat.LTE || c.rat == Rat.NR) "TAC " else "LAC ") + it) }
    c.cid?.let { cid ->
        add(if (c.rat == Rat.LTE) "CI $cid (eNB ${cid / 256}-${cid % 256})" else "CID $cid")
    }
    c.pci?.let { add("PCI $it") }
    c.arfcn?.let { add("ARFCN $it") }
    c.rsrp?.let { add("$it dBm") }
}.joinToString("  ")

/** The reference data in the app, the recordings on the phone, and sending them (moved here from the settings). */
@Composable
private fun DataCard(vm: MainViewModel, ref: ReferenceData) {
    val stats by vm.journalStats.collectAsStateWithLifecycle()
    SectionCard(stringResource(R.string.settings_data)) {
        Text(
            stringResource(
                R.string.settings_reference,
                persianDigits(ref.network.stations.size),
                persianDigits(ref.knowledge.servingCellCount),
                ref.dataVersion ?: "—",
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        stats?.let {
            Text(
                stringResource(R.string.settings_journal, persianDigits(it.sessions),
                    persianDigits(it.unexportedSessions), persianDigits(it.scans)),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Button(onClick = vm::export, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(stringResource(R.string.settings_export))
        }
        OutlinedButton(onClick = vm::deleteExported, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_delete_exported))
        }
    }
}
