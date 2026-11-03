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
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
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
    /** Short route (icons) instead of the detailed one. */
    var summary by rememberSaveable { mutableStateOf(false) }
    // Times are recomputed every 15 s and at every new station.
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(15_000); value = System.currentTimeMillis() }
    }
    val nowS = TehranClock.secondOfDay(now)

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val active = trip
        if (active != null) {
            val progress = state.estimate.trip
            val plan = progress?.plan.orEmpty()
            if (plan.size < 2) {
                SectionCard(stringResource(R.string.trip_to, network.stationById[active.destinationId]?.nameFa.orEmpty())) {
                    Text(stringResource(R.string.waiting_first_station))
                }
            } else {
                val times = remember(plan, state.schedule?.journey, nowS / 15, state.estimate.stationId) {
                    JourneyTimes.of(network, plan, state.schedule?.journey, nowS)
                }
                JourneyHero(times, network, active.destinationId, progress?.totalStops, progress?.stopsLeft)
                if (summary) JourneySummary(times, network)
                else JourneyTimeline(times, network, state.estimate.stationId, walking = state.walk.walking)
                RouteModeButton(summary) { summary = !summary }
            }
            OutlinedButton(onClick = vm::cancelTrip, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.trip_cancel)) }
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
        Button(
            onClick = {
                dest?.let { vm.startTrip(it, origin) }
                // The origin is for this start only; left in the form it pulled a later trip
                // (restarted mid-ride) back to the old origin (Ahang -> Azadegan, Nov 2026).
                origin = null
            },
            enabled = dest != null,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(stringResource(R.string.trip_start)) }
        if (dest != null && start != null) {
            if (plan == null) Banner(stringResource(R.string.trip_no_route), MaterialTheme.colorScheme.errorContainer)
            else {
                // Leaving now: when would we arrive, and how does the route go?
                val journey = remember(plan, nowS / 60, advisor) { advisor?.journey(plan, null, nowS, TehranClock.dayType(now)) }
                val times = remember(plan, journey, nowS / 15) { JourneyTimes.of(network, plan, journey, nowS) }
                JourneyHero(times, network, dest, null, null)
                if (summary) JourneySummary(times, network) else JourneyTimeline(times, network, currentId = null)
                RouteModeButton(summary) { summary = !summary }
            }
        }

    }
}
