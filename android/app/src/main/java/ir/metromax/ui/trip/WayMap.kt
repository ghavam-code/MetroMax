package ir.metromax.ui.trip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.engine.Estimate
import ir.metromax.model.MapPlane
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode
import ir.metromax.planner.Leg
import ir.metromax.planner.Place
import ir.metromax.planner.PlannedWay
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.map.MapGeometry
import ir.metromax.ui.map.MapOverlay
import ir.metromax.ui.map.MetroMap
import ir.metromax.ui.map.rememberBaseMap
import ir.metromax.ui.map.rememberMapViewState
import ir.metromax.util.format.persianDigits

/**
 * A planned way on the city map: the metro and BRT rides along their real tracks, the walks dotted, the two ends
 * as A and B, and under it what part of the way is walking, BRT and metro.
 */
@Composable
internal fun WayPanel(
    way: PlannedWay,
    network: MetroNetwork,
    plane: MapPlane,
    from: Place,
    to: Place
) {
    val geometry = remember(network, plane) { MapGeometry(network, plane, geographic = true) }
    val baseMap by rememberBaseMap(plane.city)
    val drawn = remember(way, from, to, geometry) { WayOnMap.of(way, geometry, from, to) }
    SectionCard(stringResource(R.string.way_map_title)) {
        Box(Modifier
            .fillMaxWidth()
            .height(320.dp)
            .clip(RoundedCornerShape(14.dp))) {
            MetroMap(
                network = network,
                geometry = geometry,
                estimate = Estimate.Empty,
                riding = false,
                destinationId = null,
                pathStations = drawn.stations,
                selectedStationId = null,
                onStationTap = {},
                baseMap = baseMap,
                overlay = drawn.overlay,
                fitBounds = drawn.bounds,
                viewState = rememberMapViewState(
                    way.cameraKey(),
                    from.stationId,
                    to.stationId,
                    from.lat,
                    from.lon,
                    to.lat,
                    to.lon,
                ),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val walk = way.legs.filterIsInstance<Leg.Walk>().sumOf { it.seconds }
            val brt = way.rides.filter { network.lineById[it.lineId]?.mode == TransitMode.BRT }
                .sumOf { it.seconds }
            val metro = way.rides.filter { network.lineById[it.lineId]?.mode == TransitMode.METRO }
                .sumOf { it.seconds }
            if (walk > 0) LegendItem(
                Icons.AutoMirrored.Filled.DirectionsWalk,
                Color(0xFFE65100),
                R.string.way_walk,
                walk
            )
            if (brt > 0) LegendItem(
                Icons.Default.DirectionsBus,
                Color(0xFF00897B),
                R.string.way_brt,
                brt
            )
            if (metro > 0) LegendItem(
                Icons.Default.DirectionsSubway,
                MaterialTheme.colorScheme.primary,
                R.string.way_metro,
                metro
            )
        }
    }
}

@Composable
private fun LegendItem(icon: ImageVector, color: Color, label: Int, seconds: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = color)
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(label, persianDigits((seconds + 59) / 60)),
            style = MaterialTheme.typography.labelMedium
        )
    }
}

/** A way turned into what the map draws: its stations, the walks, the ends and the part of the world to fit. */
internal class WayOnMap(val stations: Set<Int>, val overlay: MapOverlay, val bounds: Rect) {
    companion object {
        fun of(way: PlannedWay, geometry: MapGeometry, from: Place, to: Place): WayOnMap {
            val start = geometry.project(from.lat, from.lon)
            val end = geometry.project(to.lat, to.lon)
            val stations = linkedSetOf<Int>()
            val labelled = linkedSetOf<Int>()
            val walks = mutableListOf<Pair<Offset, Offset>>()
            val all = mutableListOf(start, end)
            // The cursor: where the way is now. A walk goes from it to the next boarding station (or to the end).
            var cursor: Offset? = start
            way.legs.forEachIndexed { i, leg ->
                when (leg) {
                    is Leg.Ride -> {
                        stations += leg.stations
                        labelled += leg.stations.first()
                        labelled += leg.stations.last()
                        leg.stations.forEach { geometry.points[it]?.let(all::add) }
                        cursor = geometry.points[leg.stations.last()]
                    }

                    is Leg.Walk -> {
                        val next = way.legs.getOrNull(i + 1)
                        val target =
                            if (next is Leg.Ride) geometry.points[next.stations.first()] else end
                        cursor?.let { at -> target?.let { walks += at to it } }
                        cursor = target
                    }
                }
            }
            val xs = all.map { it.x }
            val ys = all.map { it.y }
            val pad = 500f
            val bounds = Rect(xs.min() - pad, ys.min() - pad, xs.max() + pad, ys.max() + pad)
            return WayOnMap(
                stations,
                MapOverlay(walks, listOf(start to "A", end to "B"), labelled),
                bounds
            )
        }
    }
}

/** Path identity without wait times, so a new minute does not reset the way map's camera. */
internal fun PlannedWay.cameraKey(): String = legs.joinToString(";") { leg ->
    when (leg) {
        is Leg.Walk -> "w:${leg.from}:${leg.to}"
        is Leg.Ride -> "r:${leg.lineId}:${leg.stations.joinToString(",")}"
    }
}
