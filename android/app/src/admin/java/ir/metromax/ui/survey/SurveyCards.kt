package ir.metromax.ui.survey

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.model.CellObservation
import ir.metromax.model.MotionState
import ir.metromax.model.Rat
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits
import java.util.Locale
import ir.metromax.data.settings.shown

/** "Previous / next: name", small, under an arrow. */
@Composable
internal fun Neighbour(caption: String, name: String) {
    Text(
        caption,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
        name,
        style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center,
        maxLines = 2
    )
}

@Composable
internal fun CellsCard(state: TrackingState, ref: ReferenceData) {
    SectionCard(stringResource(R.string.survey_cells)) {
        val motion = when (state.motion.state) {
            MotionState.MOVING -> stringResource(R.string.motion_moving)
            MotionState.STILL -> stringResource(R.string.motion_still)
            MotionState.UNKNOWN -> stringResource(R.string.motion_unknown)
        }
        val level = state.motion.level?.let { String.format(Locale.US, " (%.2f)", it) }.orEmpty()
        Text(
            stringResource(R.string.survey_motion, motion + level),
            style = MaterialTheme.typography.bodySmall
        )
        state.pressureHpa?.let {
            Text(
                stringResource(R.string.survey_pressure, String.format(Locale.US, "%.1f", it)),
                style = MaterialTheme.typography.bodySmall
            )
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
                (sim?.name ?: stringResource(
                    R.string.survey_sim,
                    persianDigits(slot + 1)
                )) + "  (${cells.first().operator})",
                style = MaterialTheme.typography.titleSmall,
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            cells.sortedWith(compareByDescending<CellObservation> { it.registered }.thenByDescending {
                it.rsrp ?: -200
            })
                .forEach { CellRow(it, ref) }
        }
    }
}

@Composable
private fun CellRow(cell: CellObservation, ref: ReferenceData) {
    val mapped = ref.knowledge.stationsFor(cell).maxByOrNull { it.p }
    val mappedName = mapped?.let { ref.network.stationById[it.stationId]?.shown() }
    Column(Modifier
        .fillMaxWidth()
        .padding(vertical = 3.dp)) {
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
        Text(
            describe(cell),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace
        )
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
internal fun DataCard(vm: MainViewModel, ref: ReferenceData) {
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
                stringResource(
                    R.string.settings_journal, persianDigits(it.sessions),
                    persianDigits(it.unexportedSessions), persianDigits(it.scans)
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Button(onClick = vm::export, modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)) {
            Text(stringResource(R.string.settings_export))
        }
        OutlinedButton(onClick = vm::deleteExported, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_delete_exported))
        }
    }
}
