@file:OptIn(ExperimentalLayoutApi::class)

package ir.metromax.ui.live

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import ir.metromax.R
import ir.metromax.engine.CellKnowledge
import ir.metromax.engine.TripProgress
import ir.metromax.model.MetroNetwork
import ir.metromax.schedule.JourneyEta
import ir.metromax.schedule.TehranClock
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.components.rememberNow
import ir.metromax.ui.trip.JourneyHero
import ir.metromax.ui.trip.JourneyTimes
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

@Composable
private fun LabeledName(label: String, name: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(name, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ConfirmCard(stationName: String, onYes: () -> Unit, onNo: () -> Unit) {
    Banner(
        stringResource(R.string.feedback_question, bidiIsolate(stationName)),
        MaterialTheme.colorScheme.secondaryContainer
    ) {
        FlowRow(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onYes) { Text(stringResource(R.string.yes)) }
            OutlinedButton(onClick = onNo) { Text(stringResource(R.string.no)) }
        }
    }
}

/** The trip at a glance: minutes left, arrival time, progress by line (details in the trip tab). */
@Composable
internal fun TripSummary(
    trip: TripProgress,
    network: MetroNetwork,
    journey: JourneyEta?,
    onCancel: () -> Unit
) {
    if (trip.plan.size < 2) {
        SectionCard(
            stringResource(
                R.string.trip_to,
                bidiIsolate(network.stationById[trip.trip.destinationId]?.shown().orEmpty())
            )
        ) {
            Text(stringResource(R.string.waiting_first_station))
            OutlinedButton(onClick = onCancel, modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    stringResource(R.string.trip_cancel)
                )
            }
        }
        return
    }
    val now by rememberNow(15_000)
    val nowS = TehranClock.secondOfDay(now)
    val times = remember(trip.plan, journey, nowS / 15) {
        JourneyTimes.of(
            network,
            trip.plan,
            journey,
            nowS
        )
    }
    JourneyHero(times, network, trip.trip.destinationId, trip.totalStops, trip.stopsLeft)
    OutlinedButton(
        onClick = onCancel,
        modifier = Modifier.fillMaxWidth()
    ) { Text(stringResource(R.string.trip_cancel)) }
}

/** Technical details, folded away: the "is this right?" question and what each SIM hears. */
@Composable
private fun DetailsCard(state: TrackingState, knowledge: CellKnowledge?) {
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open },
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                stringResource(
                    R.string.sim_summary,
                    name,
                    persianDigits(cells.size),
                    persianDigits(known)
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
