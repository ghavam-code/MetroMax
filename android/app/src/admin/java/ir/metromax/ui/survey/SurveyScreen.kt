package ir.metromax.ui.survey

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.Dropdown
import ir.metromax.ui.components.LineBadge
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.StationSearchDialog
import ir.metromax.ui.components.permissions.PermissionNeed
import ir.metromax.ui.components.permissions.rememberPermissionGate
import ir.metromax.ui.theme.StopRed
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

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
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(stringResource(R.string.survey_title)) {
            Text(
                stringResource(R.string.survey_explain),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            if (surveying) {
                // Red like every stop button; it ends the data collection only, never the tracking.
                Button(
                    onClick = vm::stopSurvey,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StopRed,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Stop, null); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.survey_stop))
                }
            } else {
                Button(
                    onClick = { gate(PermissionNeed.TRACKING) { vm.startSurvey() } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FiberManualRecord, null); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.survey_start))
                }
            }
            if (surveying) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(
                        R.string.survey_stats,
                        persianDigits(state.recordedScans),
                        persianDigits(state.marks)
                    )
                )
                DetectionDiagnostics(state, network)
                // The GPS is recorded with every scan of a survey (GpsPolicy): show whether there is a fix now.
                val fix =
                    state.gps?.takeIf { state.gpsOn && System.currentTimeMillis() - it.timeMillis < 10_000 }
                Text(
                    if (fix != null) stringResource(
                        R.string.survey_gps_fix,
                        persianDigits(fix.accuracyM.toInt())
                    )
                    else stringResource(R.string.survey_gps_searching),
                    style = MaterialTheme.typography.bodySmall,
                )
                state.lastMarkStationId?.let { id ->
                    network.stationById[id]?.let {
                        Text(
                            stringResource(
                                R.string.survey_last_mark,
                                it.shown()
                            )
                        )
                    }
                }
            }
            if (state.stalls > 0) {
                Spacer(Modifier.height(6.dp))
                Banner(
                    pluralStringResource(R.plurals.survey_stalls, state.stalls, persianDigits(state.stalls)),
                    MaterialTheme.colorScheme.errorContainer
                )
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
                        resources.getString(
                            R.string.line_with_termini,
                            line.shown(),
                            a.shown(),
                            b.shown()
                        )
                    } ?: line.shown()
                },
                onSelect = { lineId = it.id; routeId = null; stationId = null },
                leading = { LineBadge(it, 22) },
            )
            Spacer(Modifier.height(8.dp))
            if (lineId == null) {
                Text(
                    stringResource(R.string.survey_pick_line),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Dropdown(
                    label = stringResource(R.string.survey_direction),
                    options = routes,
                    selected = route,
                    optionText = { it.shown() },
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
        val previousName = stationIds.getOrNull(index - 1)?.let { network.stationById[it]?.shown() }
        val nextName = stationIds.getOrNull(index + 1)?.let { network.stationById[it]?.shown() }
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = (color ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.12f)
            ),
        ) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.Top) {
                // Auto-mirrored icons: "Left" means "back" and points right in RTL. Under each arrow
                // the station it goes to, so the user always knows which way is which.
                Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = {
                        stationIds.getOrNull(index - 1)?.let { stationId = it }
                    }, enabled = index > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null)
                    }
                    previousName?.let { Neighbour(stringResource(R.string.survey_previous), it) }
                }
                Text(
                    station?.shown() ?: stringResource(R.string.survey_select_station),
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 10.dp)
                        .clickable(enabled = lineId != null) { pickerOpen = true },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = { stationIds.getOrNull(index + 1)?.let { stationId = it } },
                        enabled = index in 0 until stationIds.lastIndex
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    }
                    nextName?.let { Neighbour(stringResource(R.string.survey_next), it) }
                }
            }
        }
        SurveyClock()
        Button(
            // The station stays: the user moves to the next one with the arrow, when the train gets there.
            onClick = { stationId?.let { vm.mark(it, lineId = lineId) } },
            enabled = surveying && station != null,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp),
        ) {
            Icon(Icons.Default.Place, null); Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.survey_mark, station?.shown().orEmpty()),
                style = MaterialTheme.typography.titleMedium
            )
        }

        CellsCard(state, ref)
        DataCard(vm, ref)
        RecordingsCard(recordingOn = surveying)
    }

    if (pickerOpen) {
        StationSearchDialog(network, onDismiss = { pickerOpen = false }, onSelect = {
            stationId = it.id
            pickerOpen = false
        })
    }
}
