package ir.metromax.ui.trip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode
import ir.metromax.planner.Leg
import ir.metromax.planner.PlannedWay
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.components.LineBadge
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown
import ir.metromax.data.settings.shownWalk

/** "مترو خط ۳" or "BRT خط ۲". */
@Composable
fun lineName(line: Line): String =
    if (line.mode == TransitMode.BRT) stringResource(
        R.string.mode_brt_line,
        persianDigits(line.ref.filter(Char::isDigit))
    )
    else stringResource(R.string.mode_metro_line, persianDigits(line.ref))

/**
 * A way over metro, BRT and walking: the minutes in all and when it arrives, then each leg - the
 * walk to the first stop, each ride with its wait, the walks between modes, the last walk.
 */
@Composable
fun RoutePlanView(
    way: PlannedWay,
    network: MetroNetwork,
    nowS: Int,
    tracked: List<Leg.Ride> = emptyList()
) {
    SectionCard(stringResource(R.string.route_title)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                persianDigits((way.seconds + 59) / 60),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.route_minutes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Text(
            stringResource(
                R.string.route_arrive,
                persianDigits(TehranClock.hhmm((nowS + way.seconds) % 86_400))
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    SectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            way.legs.forEach { leg ->
                when (leg) {
                    is Leg.Walk -> Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.AutoMirrored.Filled.DirectionsWalk, null, Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(
                                R.string.route_walk,
                                bidiIsolate(shownWalk(leg.from, network)),
                                bidiIsolate(shownWalk(leg.to, network)),
                                persianDigits(leg.meters),
                                persianDigits((leg.seconds + 59) / 60)
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    is Leg.Ride -> {
                        val line = network.lineById[leg.lineId]
                        val first = bidiIsolate(network.stationById[leg.stations.first()]?.shown().orEmpty())
                        val last = bidiIsolate(network.stationById[leg.stations.last()]?.shown().orEmpty())
                        Row(verticalAlignment = Alignment.Top) {
                            line?.let { LineBadge(it, 26) }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    (line?.let { lineName(it) }.orEmpty()) + " • " + pluralStringResource(
                                        R.plurals.route_stops,
                                        leg.stops,
                                        persianDigits(leg.stops),
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    stringResource(R.string.route_ride_from_to, first, last),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    stringResource(
                                        R.string.route_ride_times,
                                        persianDigits((leg.waitSeconds + 59) / 60),
                                        persianDigits((leg.rideSeconds + 59) / 60)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                // The part the app follows (the metro): the rest is only shown.
                                if (leg in tracked) Text(
                                    stringResource(R.string.route_tracked),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    val note =
        if (tracked.isEmpty()) R.string.route_estimate_note else R.string.route_estimate_tracked_note
    Text(
        stringResource(note), style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth()
    )
}
