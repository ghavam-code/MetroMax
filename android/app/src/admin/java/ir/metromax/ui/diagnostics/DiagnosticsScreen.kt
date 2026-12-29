package ir.metromax.ui.diagnostics

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.diagnostics.DiagnosticsSnapshot
import ir.metromax.diagnostics.ResourceDiagnostics
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.openSafely

/** Admin-only resource report. Opening it never starts GPS, a scan, a timer or a wake lock. */
@Composable
fun DiagnosticsScreen(vm: MainViewModel) {
    val tracking by vm.tracking.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }
    val enabled by ResourceDiagnostics.enabled.collectAsStateWithLifecycle()
    val current = remember(tracking, tick, enabled) { ResourceDiagnostics.snapshot() }
    val last = remember(tracking, tick) { ResourceDiagnostics.lastSnapshot() }
    val context = LocalContext.current
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                stringResource(R.string.diag_explain),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item {
            OutlinedButton(onClick = { ResourceDiagnostics.setEnabled(context, !enabled) }) {
                Text(stringResource(if (enabled) R.string.diag_disable else R.string.diag_enable))
            }
        }
        if (enabled) item { RideCard(stringResource(R.string.diag_current), current) }
        last?.let { item { RideCard(stringResource(R.string.diag_last), it) } }
        item {
            ActionRow(
                { modifier ->
                    Button(onClick = { tick++ }, modifier = modifier) {
                        Text(stringResource(R.string.diag_refresh))
                    }
                },
                { modifier ->
                    OutlinedButton(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, ResourceDiagnostics.markdown())
                            context.openSafely(Intent.createChooser(send, context.getString(R.string.diag_share)))
                        },
                        modifier = modifier,
                    ) { Text(stringResource(R.string.diag_share)) }
                },
            )
        }
    }
}

@Composable
private fun RideCard(title: String, snap: DiagnosticsSnapshot) {
    SectionCard(title) {
        Line(stringResource(R.string.diag_version, snap.versionName, snap.versionCode.toString()))
        Line(stringResource(R.string.diag_gps_requested, yesNo(snap.gpsRequested)))
        Line(stringResource(R.string.diag_gps_hardware, yesNo(snap.gpsRegistered)))
        Line(stringResource(R.string.diag_gps_reasons, snap.gpsReasons.joinToString().ifEmpty { "-" }))
        Line(stringResource(R.string.diag_gps_clients, snap.gpsClients.joinToString().ifEmpty { "-" }))
        Line(stringResource(R.string.diag_gps_on_ms, snap.gpsOnMs.toString()))
        Line(stringResource(R.string.diag_gps_starts, snap.gpsStarts.toString(), snap.gpsStops.toString()))
        Line(stringResource(R.string.diag_gps_fixes, snap.gpsFixes.toString()))
        Line(stringResource(R.string.diag_gps_gap, snap.gpsFixGapMs?.toString() ?: "-"))
        Line(stringResource(R.string.diag_fix_age, snap.lastFixAgeMs?.toString() ?: "-", snap.lastFixAccuracyM?.toInt()?.toString() ?: "-"))
        Line(stringResource(R.string.diag_cells, snap.cellScans.toString(), snap.meanCellGapMs?.toString() ?: "-"))
        snap.modem.forEach { (slot, m) ->
            Line(stringResource(R.string.diag_modem, if (slot < 0) "-" else (slot + 1).toString(),
                m.requests, m.replies, m.timeouts, m.errors))
        }
        Line(stringResource(R.string.diag_cell_slots, snap.cellBySlot.entries.joinToString { "${it.key}:${it.value}" }.ifEmpty { "-" }))
        Line(stringResource(R.string.diag_trip, yesNo(snap.tripOn), yesNo(snap.surveyOn), yesNo(snap.autoLog)))
        Line(stringResource(R.string.diag_vehicle, snap.vehicle, yesNo(snap.undergroundHold)))
        Line(stringResource(R.string.diag_service, snap.serviceMs.toString()))
        Line(stringResource(R.string.diag_wake, yesNo(snap.wakeHeld), snap.wakeMs.toString()))
        Line(stringResource(R.string.diag_report_ms, snap.reportMs.toString()))
    }
}

@Composable
private fun Line(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun yesNo(value: Boolean) = stringResource(if (value) R.string.yes else R.string.no)
