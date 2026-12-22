package ir.metromax.ui.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode
import ir.metromax.schedule.JourneyEta
import ir.metromax.schedule.RouteDepartures
import ir.metromax.schedule.ScheduleInfo
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.components.LineBadge
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits
import kotlin.math.abs
import ir.metromax.data.settings.shown

private fun clock(s: Int) = persianDigits(TehranClock.hhmm(s))

private fun MetroNetwork.routeName(routeId: String?) =
    routes.firstOrNull { it.id == routeId }?.shown().orEmpty()

/** "Your train": which scheduled train, its delay, the next stops and the trip's arrival. */
@Composable
fun ScheduleCard(info: ScheduleInfo, network: MetroNetwork, destinationId: Int?) {
    val train = info.train
    if (train == null && info.journey == null) return
    // A BRT journey has no timetable behind it: say it is an estimate.
    val brt =
        info.journey?.legs?.any { network.lineById[it.lineId]?.mode == TransitMode.BRT } == true
    SectionCard(stringResource(if (brt && train == null) R.string.sched_title_brt else R.string.sched_title)) {
        if (train != null) {
            val line = network.lineById[train.train.lineId]
            Row(verticalAlignment = Alignment.CenterVertically) {
                line?.let { LineBadge(it, 24) }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (train.reliable) stringResource(
                        R.string.sched_train,
                        persianDigits(train.train.tripNo),
                        network.routeName(train.train.routeId)
                    )
                    else network.routeName(train.train.routeId),
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f),
                )
                Text(
                    if (train.reliable) delayText(train.delayS) else stringResource(R.string.sched_off_schedule),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (!train.reliable || train.delayS > 120) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
            if (info.nextStops.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                info.nextStops.forEach { (station, t) ->
                    Row {
                        Text(
                            network.stationById[station]?.shown().orEmpty(),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(clock(t), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        info.journey?.let { journey ->
            if (train != null) HorizontalDivider(Modifier.padding(vertical = 8.dp))
            JourneyLines(journey, network, destinationId, onBoardKnown = train != null)
        }
        Text(
            stringResource(if (brt) R.string.sched_note_with_bus else R.string.sched_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

/** Arrival at the destination and every connection on the way. */
@Composable
fun JourneyLines(
    journey: JourneyEta,
    network: MetroNetwork,
    destinationId: Int?,
    onBoardKnown: Boolean
) {
    if (journey.missedLastTrain) {
        val busLeg = journey.legs.firstOrNull { it.arriveS == null }
            ?.let { network.lineById[it.lineId]?.mode == TransitMode.BRT } == true
        Text(
            stringResource(if (busLeg) R.string.sched_no_more_brt else R.string.sched_no_more),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium
        )
        return
    }
    val dest = destinationId?.let { network.stationById[it]?.shown() }
        ?: network.stationById[journey.legs.last().toStation]?.shown()
    journey.arriveS?.let {
        Text(
            stringResource(R.string.sched_eta_dest, dest.orEmpty(), clock(it)),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium
        )
    }
    journey.legs.forEachIndexed { i, leg ->
        val line = network.lineById[leg.lineId]
        val from = network.stationById[leg.fromStation]?.shown().orEmpty()
        if (leg.onBoard && onBoardKnown) return@forEachIndexed
        if (leg.departS != null && leg.arriveS != null) {
            val text = if (i == 0 && !leg.onBoard) {
                stringResource(
                    R.string.sched_leg,
                    line?.shown().orEmpty() + " " + network.routeName(leg.routeId),
                    clock(leg.departS),
                    clock(leg.arriveS),
                    from,
                    network.stationById[leg.toStation]?.shown().orEmpty()
                )
            } else {
                stringResource(
                    R.string.sched_transfer,
                    from,
                    line?.shown().orEmpty() + " " + network.routeName(leg.routeId),
                    clock(leg.departS),
                    persianDigits(((leg.waitS ?: 0) + 59) / 60)
                )
            }
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Next trains at a station, per direction. */
@Composable
fun DeparturesCard(
    departures: List<RouteDepartures>,
    nowS: Int,
    network: MetroNetwork,
    title: String
) {
    if (departures.isEmpty()) return
    val resources = LocalResources.current
    fun minutes(seconds: Int): String =
        if (seconds < 60) resources.getString(R.string.sched_now)
        else resources.getString(R.string.sched_minutes, persianDigits(seconds / 60))
    SectionCard(title) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            departures.forEach { d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    network.lineById[d.lineId]?.let { LineBadge(it, 20) }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        network.routeName(d.routeId),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        d.timesS.joinToString("  •  ") { t -> minutes(t - nowS) + " (" + clock(t) + ")" },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun delayText(delayS: Int): String = when {
    abs(delayS) < 60 -> stringResource(R.string.sched_on_time)
    delayS > 0 -> stringResource(R.string.sched_late, persianDigits((delayS + 30) / 60))
    else -> stringResource(R.string.sched_early, persianDigits((-delayS + 30) / 60))
}
