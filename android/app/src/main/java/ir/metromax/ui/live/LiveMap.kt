@file:OptIn(ExperimentalLayoutApi::class)

package ir.metromax.ui.live

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.model.MapPlane
import ir.metromax.ui.map.rememberBaseMap
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.components.rememberNow
import ir.metromax.engine.TransferGuide
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.LineBadges
import ir.metromax.ui.components.SectionCard
import ir.metromax.schedule.ScheduleAdvisor
import ir.metromax.schedule.ServiceDays
import ir.metromax.schedule.TehranClock
import ir.metromax.schedule.Timetable
import ir.metromax.ui.map.MapGeometry
import ir.metromax.ui.map.MetroMap
import ir.metromax.ui.map.StationFocus

@Composable
internal fun LiveMap(
    state: TrackingState, all: MetroNetwork, metro: MetroNetwork, brt: MetroNetwork?, timetable: Timetable?, advisor: ScheduleAdvisor?,
    plane: MapPlane, pro: Boolean, onSetDestination: (Int) -> Unit, modifier: Modifier = Modifier,
    /** A station found with the board's search: centred and opened (its card), like a tap on it. */
    focus: StationFocus? = null,
    /** Lines not open yet: drawn greyed with a "closed" sign on the metro map, nothing more. */
    closed: MetroNetwork? = null,
) {
    // Four maps, three switches: 1 the plain metro map (only when nothing else is on), 2 the real metro
    // with its true bends (M with B or the city), 3 the real BRT (B), 4 the Tehran city map (map button).
    val hasBrt = all.lines.size != metro.lines.size
    var metroOn by rememberSaveable { mutableStateOf(true) }
    var brtWanted by rememberSaveable { mutableStateOf(false) }
    var cityOn by rememberSaveable { mutableStateOf(false) }
    var trainsOn by rememberSaveable { mutableStateOf(false) }
    // The GPS found a BRT stop: show the BRT layer, with the stop's pulsing dot.
    val atBrtStop = state.brtStopId != null
    LaunchedEffect(atBrtStop) { if (atBrtStop) brtWanted = true }
    val brtOn = hasBrt && brtWanted
    // At least one layer stays on: when the last goes off, the metro comes back.
    fun settle() { if (!metroOn && !brtOn && !cityOn) metroOn = true }
    // The plain map is gone: it is always the real metro (true bends); the street map is the optional layer.
    val realMap = true
    val baseMap by rememberBaseMap(plane.city, enabled = cityOn)
    val brtOnly = brt
    val network = when {
        metroOn && brtOn -> all
        brtOn && brtOnly != null -> brtOnly
        else -> metro
    }
    // The closed lines join the map (only where the metro shows); the network the rest uses stays the open one.
    val mapNetwork = remember(network, closed, metroOn) { if (closed != null && metroOn) network.withClosed(closed) else network }
    val closedOnly = remember(network, closed) { closed?.stations?.map { it.id }?.filter { network.stationById[it] == null }?.toSet().orEmpty() }
    val geometry = remember(mapNetwork, realMap, plane, closed, closedOnly) {
        MapGeometry(mapNetwork, plane, realMap, closed?.lines?.mapTo(HashSet()) { it.id }.orEmpty(), closedOnly)
    }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val trip = state.estimate.trip
    val path = remember(trip) { trip?.plan?.mapTo(HashSet()) { it.stationId }.orEmpty() }
    val estimate = state.estimate
    // On a train: we arrived here from the previous station and keep going. Not at the trip's
    // line change or its destination, where the user gets off.
    val transferAt = remember(trip) { trip?.let { TransferGuide.next(network, it.plan)?.stationId } }
    val riding = state.trackingOn && estimate.previousStationId != null && estimate.travelRouteId != null &&
        estimate.stationId != transferAt && estimate.stationId != trip?.trip?.destinationId
    val passed = remember(state.passedStationIds) { state.passedStationIds.toSet() }
    // Every scan brings new but often equal objects; remember(x) { x } keeps the first equal
    // one, so the map sees the same instance and skips (no full redraw every few seconds).
    val mapView = MapGeometry.mapView(estimate)
    val mapEstimate = remember(mapView) { mapView }
    val ownTrain = remember(state.schedule?.train) { state.schedule?.train }
    var trainsLocked by remember { mutableStateOf(false) }

    // The GPS dot: the user's own position on the city map (also outside the metro, for two minutes
    // after the last fix), the BRT stop it is at on the schematic one.
    val fix = state.gps
    val fixFresh = fix != null && System.currentTimeMillis() - fix.timeMillis <= GPS_SHOWN_MS && fix.accuracyM <= GPS_MAX_ACCURACY_M
    // Outside a ride the phone's own receiver shows where the user is (owner, Nov 2026), only while this screen is visible.
    val phoneFix = rememberPhoneFix(enabled = !state.trackingOn, maxAgeMs = GPS_SHOWN_MS)
    val phoneFresh = phoneFix != null && System.currentTimeMillis() - phoneFix.timeMillis <= GPS_SHOWN_MS && phoneFix.accuracyM <= GPS_MAX_ACCURACY_M
    LaunchedEffect(focus) { focus?.let { selected = it.stationId } }
    val gpsPoint: Offset? = when {
        !state.trackingOn -> phoneFix?.takeIf { phoneFresh }?.let { geometry.project(it.lat, it.lon) }
        state.brtStopId != null && geometry.points.containsKey(state.brtStopId) -> state.brtStopId?.let { geometry.points[it] }
        fix != null && fixFresh -> geometry.project(fix.lat, fix.lon)
        else -> null
    }

    Box(modifier) {
        MetroMap(
            network = mapNetwork,
            geometry = geometry,
            estimate = mapEstimate,
            riding = riding,
            destinationId = trip?.trip?.destinationId,
            pathStations = path,
            selectedStationId = selected,
            onStationTap = { selected = it.takeIf { (metroOn || brtOn) && it !in closedOnly } },
            modifier = Modifier.fillMaxSize(),
            timetable = timetable,
            ownTrain = ownTrain,
            liveTrainsAllowed = pro,
            onTrainsLocked = { trainsLocked = true },
            passedStations = passed,
            gpsPoint = gpsPoint,
            baseMap = baseMap,
            geographicStyle = cityOn,
            onToggleStyle = { cityOn = !cityOn; settle() },
            brtShown = if (hasBrt) brtOn else null,
            onToggleBrt = { brtWanted = !brtWanted; settle() },
            metroShown = metroOn,
            hideNetwork = !metroOn && !brtOn,
            // Trains and the metro layer go together: no metro, no trains; trains asked for, metro on.
            onToggleMetro = { metroOn = !metroOn; if (!metroOn) trainsOn = false; settle() },
            trainsOn = trainsOn,
            onTrainsToggle = { trainsOn = !trainsOn; if (trainsOn) metroOn = true },
            focus = focus,
        )
        if (trainsLocked) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 120.dp, start = 10.dp, end = 10.dp)) {
                Banner(stringResource(R.string.pro_live_trains_locked))
            }
        }
        // A tapped station: its name, lines, "set as destination" and the next trains - over the bottom of the map.
        val station = selected?.let { network.stationById[it] }
        if (station != null) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 340.dp)
                    .padding(start = 8.dp, end = 8.dp, bottom = 72.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(station.nameFa, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(station.nameEn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LineBadges(network.linesOf(station.id), 26)
                    }
                    // Tracking is for the metro: a BRT stop cannot be a trip's destination.
                    FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        if (!network.isBrtStation(station.id)) {
                            Button(onClick = { onSetDestination(station.id); selected = null }) {
                                Text(stringResource(R.string.map_set_destination))
                            }
                        }
                        OutlinedButton(onClick = { selected = null }) { Text(stringResource(R.string.map_close)) }
                    }
                }
                // Next trains at the tapped station (from the timetable, also without tracking).
                // A ticking clock keeps the "arriving in N min" counts falling while the station is open.
                if (advisor != null && !network.isBrtStation(station.id)) {
                    val now by rememberNow(5_000)
                    val nowS = TehranClock.secondOfDay(now)
                    val departures = remember(station.id, nowS / 15) { advisor.departuresAt(station.id, ServiceDays.at(now)) }
                    DeparturesCard(departures, nowS, network, stringResource(R.string.sched_departures))
                }
            }
        }
    }
}

/** The GPS dot stays on the map this long after the last fix; a rougher fix is not shown at all. */
private const val GPS_SHOWN_MS = 120_000L

private const val GPS_MAX_ACCURACY_M = 150f
