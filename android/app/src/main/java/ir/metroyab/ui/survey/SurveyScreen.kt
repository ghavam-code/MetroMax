package ir.metroyab.ui.survey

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
import ir.metroyab.tracking.TrackingMode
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

    var lineId by rememberSaveable { mutableStateOf(network.lines.firstOrNull()?.id) }
    var routeId by rememberSaveable { mutableStateOf<String?>(null) }
    var stationId by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastMarked by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    val routes = lineId?.let(network::routesOfLine).orEmpty()
    val route = routes.firstOrNull { it.id == routeId } ?: routes.firstOrNull()
    LaunchedEffect(route?.id) {
        if (route == null || stationId in route.stopIds) return@LaunchedEffect
        // After changing line at an interchange, continue from the station just marked.
        val ids = route.stopIds
        val lastMark = state.lastMarkStationId
        stationId = when (lastMark) {
            in ids -> ids.getOrNull(ids.indexOf(lastMark) + 1) ?: lastMark
            else -> ids.firstOrNull()
        }
    }
    LaunchedEffect(stationId, route?.id) {
        // A terminus can only be left one way: pick the direction that starts there.
        val id = stationId ?: return@LaunchedEffect
        if (route != null && route.stopIds.lastOrNull() == id) {
            routes.firstOrNull { it.stopIds.firstOrNull() == id }?.let { routeId = it.id }
        }
    }
    val surveying = state.running && state.mode == TrackingMode.SURVEY

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(stringResource(R.string.survey_title)) {
            Text(stringResource(R.string.survey_explain), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            when {
                surveying -> OutlinedButton(onClick = vm::stopTracking, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Stop, null); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.stop_tracking))
                }
                else -> Button(onClick = { vm.startTracking(TrackingMode.SURVEY) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.FiberManualRecord, null); Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (state.running) R.string.survey_switch else R.string.survey_start))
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
                onSelect = { lineId = it.id; routeId = null },
                leading = { LineBadge(it, 22) },
            )
            Spacer(Modifier.height(8.dp))
            Dropdown(
                label = stringResource(R.string.survey_direction),
                options = routes,
                selected = route,
                optionText = { it.nameFa },
                onSelect = { routeId = it.id },
            )
        }

        val station = stationId?.let { network.stationById[it] }
        // Only stations where trains stop: those under construction are skipped.
        val stationIds = route?.stopIds.orEmpty()
        val index = stationIds.indexOf(stationId)
        val color = lineId?.let { network.lineById[it] }?.let { lineColor(it.color) }
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = (color ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.12f)),
        ) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Auto-mirrored icons: "Left" means "back" and points right in RTL.
                IconButton(onClick = { stationIds.getOrNull(index - 1)?.let { stationId = it } }, enabled = index > 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null)
                }
                Text(
                    station?.nameFa ?: stringResource(R.string.survey_select_station),
                    modifier = Modifier.weight(1f).clickable { pickerOpen = true },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                IconButton(onClick = { stationIds.getOrNull(index + 1)?.let { stationId = it } },
                    enabled = index in 0 until stationIds.lastIndex) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
        }
        Button(
            onClick = {
                val id = stationId ?: return@Button
                // Two marks in a row reveal the direction of travel: if the previous mark is the
                // previous stop of the other direction, switch to it (so "next" moves the right way).
                val prev = lastMarked
                val direction = routes.firstOrNull { r ->
                    val s = r.stopIds
                    val i = s.indexOf(id)
                    prev != null && i > 0 && s[i - 1] == prev
                } ?: route
                if (direction != null && direction.id != route?.id) routeId = direction.id
                vm.mark(id, lineId = lineId)
                lastMarked = id
                // The next stop in this direction is the most likely next mark.
                val stops = direction?.stopIds.orEmpty()
                stops.getOrNull(stops.indexOf(id) + 1)?.let { stationId = it }
            },
            enabled = surveying && station != null,
            modifier = Modifier.fillMaxWidth().height(64.dp),
        ) {
            Icon(Icons.Default.Place, null); Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.survey_mark, station?.nameFa.orEmpty()), style = MaterialTheme.typography.titleMedium)
        }

        CellsCard(state, ref)
    }

    if (pickerOpen) {
        StationSearchDialog(network, onDismiss = { pickerOpen = false }, onSelect = {
            stationId = it.id
            pickerOpen = false
        })
    }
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
