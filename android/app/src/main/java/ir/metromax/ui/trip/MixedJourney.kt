package ir.metromax.ui.trip

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode
import ir.metromax.planner.GuidedWay
import ir.metromax.tracking.contract.MixedRoute
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.theme.lineColor
import ir.metromax.data.settings.shown

/** Both tabs keep the original stops visible while the tracker replaces its remaining plan at each change. */
@Composable
internal fun MixedJourney(
    route: MixedRoute, network: MetroNetwork, guided: GuidedWay?, currentId: Int?, summary: Boolean,
) {
    fun name(id: Int) = network.stationById[id]?.shown().orEmpty()
    val lines = remember(network, guided) {
        buildMap {
            guided?.way?.rides?.forEach { ride ->
                val line = network.lineById[ride.lineId] ?: return@forEach
                ride.stations.zipWithNext().forEach { put(it, line) }
            }
        }
    }
    route.legs.forEachIndexed { index, leg ->
        val stops = leg.stationIds
        val position = route.position(index, currentId)
        if (index > 0) {
            Text(stringResource(R.string.trip_change_stops, name(route.legs[index - 1].toId), name(leg.fromId)),
                style = MaterialTheme.typography.titleMedium)
        }
        val bus = leg.mode == TransitMode.BRT
        val label = if (bus) R.string.mode_brt_line else R.string.mode_metro_line
        val firstLine = lines[stops.first() to stops[1]]
        val title = firstLine?.let { stringResource(label, it.ref) }
            ?: stringResource(if (bus) R.string.trip_mixed_bus else R.string.trip_mixed_train)
        SectionCard(title) {
            stops.forEachIndexed { i, id ->
                val before = stops.getOrNull(i - 1)?.let { lines[it to id] }
                val after = stops.getOrNull(i + 1)?.let { lines[id to it] }
                val change = before != null && after != null && before != after
                if (change) Text(stringResource(label, requireNotNull(after).ref))
                val end = i == 0 || i == stops.lastIndex
                if (!summary || end || change || i == position) {
                    val line = after ?: before
                    val kind = when {
                        i == position -> RowKind.HERE
                        end || change -> RowKind.END
                        line != null && !network.isStop(line.id, id) -> RowKind.PASS
                        else -> RowKind.STOP
                    }
                    StationRow(id, name(id), null, line?.let { lineColor(it.color) } ?: MaterialTheme.colorScheme.primary,
                        kind, top = i > 0, bottom = i < stops.lastIndex, passed = i < position)
                }
            }
        }
    }
}
