package ir.metroyab.ui.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.PlannedStop
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.Banner
import ir.metroyab.ui.components.LineBadge
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.components.StationPickerField
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.schedule.TehranClock
import ir.metroyab.ui.live.JourneyLines
import ir.metroyab.ui.theme.lineColor

@Composable
fun TripScreen(vm: MainViewModel) {
    val reference by vm.reference.collectAsStateWithLifecycle()
    val state by vm.tracking.collectAsStateWithLifecycle()
    val trip by vm.trip.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val advisor by vm.advisor.collectAsStateWithLifecycle()
    val network = reference?.network ?: return

    var destination by rememberSaveable { mutableStateOf<Int?>(null) }
    var origin by rememberSaveable { mutableStateOf<Int?>(null) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val active = trip
        if (active != null) {
            val progress = state.estimate.trip
            val dest = network.stationById[active.destinationId]?.nameFa.orEmpty()
            SectionCard(stringResource(R.string.trip_to, dest)) {
                val plan = progress?.plan.orEmpty()
                if (plan.isEmpty()) Text(stringResource(R.string.waiting_first_station))
                else PlanList(plan, network, currentId = state.estimate.stationId)
                OutlinedButton(onClick = vm::cancelTrip, modifier = Modifier.padding(top = 12.dp)) {
                    Text(stringResource(R.string.trip_cancel))
                }
            }
            return@Column
        }

        StationPickerField(stringResource(R.string.trip_destination), network, destination, { destination = it })
        StationPickerField(
            stringResource(R.string.trip_origin), network, origin, { origin = it },
            emptyText = stringResource(R.string.trip_origin_auto), allowClear = true,
        )

        SectionCard(stringResource(R.string.trip_alarm_before)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val options = 0..2
                options.forEachIndexed { index, n ->
                    SegmentedButton(
                        selected = settings.alarmStopsBefore == n,
                        onClick = { vm.updateSettings { it.copy(alarmStopsBefore = n) } },
                        shape = SegmentedButtonDefaults.itemShape(index, options.count()),
                    ) {
                        Text(if (n == 0) stringResource(R.string.trip_alarm_at_destination)
                        else stringResource(R.string.trip_alarm_n_before, persianDigits(n)))
                    }
                }
            }
        }

        val start = origin ?: state.estimate.stationId
        val dest = destination
        val plan = remember(start, dest, network) {
            if (start != null && dest != null) network.plan(start, dest) else null
        }
        if (dest != null && start != null) {
            if (plan == null) Banner(stringResource(R.string.trip_no_route), MaterialTheme.colorScheme.errorContainer)
            else {
                // Timetable preview: leaving now, when would we arrive, and how long are the waits?
                advisor?.let { adv ->
                    val now = System.currentTimeMillis()
                    val minute = TehranClock.secondOfDay(now) / 60
                    val journey = remember(plan, minute) {
                        adv.journey(plan, null, TehranClock.secondOfDay(now), TehranClock.dayType(now))
                    }
                    journey?.let {
                        SectionCard(stringResource(R.string.sched_journey)) { JourneyLines(it, network, dest, onBoardKnown = false) }
                    }
                }
                SectionCard(stringResource(R.string.trip_route) + " • " +
                    stringResource(R.string.trip_stops, persianDigits(plan.size - 1))) {
                    PlanList(plan, network, currentId = null)
                }
            }
        }

        Button(
            onClick = { dest?.let { vm.startTrip(it, origin) } },
            enabled = dest != null,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(stringResource(R.string.trip_start)) }
    }
}

/** Vertical list of stops with the colour of the line used to reach each one. */
@Composable
private fun PlanList(plan: List<PlannedStop>, network: MetroNetwork, currentId: Int?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        plan.forEachIndexed { i, stop ->
            val station = network.stationById[stop.stationId] ?: return@forEachIndexed
            // The line leaving this stop (the next stop's lineId) colours its dot.
            val lineId = plan.getOrNull(i + 1)?.lineId ?: stop.lineId
            val line = lineId?.let { network.lineById[it] }
            val color = line?.let { lineColor(it.color) } ?: Color.Gray
            val isEnd = i == 0 || i == plan.lastIndex
            val passing = !network.isStop(stop.lineId, stop.stationId)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(if (isEnd || stop.isTransfer) 14.dp else 10.dp).background(color, CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(
                    if (passing) station.nameFa + " " + stringResource(R.string.trip_passing) else station.nameFa,
                    modifier = Modifier.weight(1f),
                    fontWeight = if (isEnd || stop.isTransfer || stop.stationId == currentId) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        stop.stationId == currentId -> MaterialTheme.colorScheme.primary
                        passing -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> Color.Unspecified
                    },
                )
                if (stop.isTransfer || i == 0) line?.let { LineBadge(it, 20) }
            }
            if (stop.isTransfer) {
                Text(
                    stringResource(R.string.transfer_at, station.nameFa),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(start = 24.dp),
                )
            }
        }
    }
}
