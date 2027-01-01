@file:OptIn(ExperimentalLayoutApi::class)

package ir.metromax.ui.live

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.guide.GuideData
import ir.metromax.engine.TransferGuide
import ir.metromax.model.GpsFix
import ir.metromax.model.MapPlane
import ir.metromax.model.MetroNetwork
import ir.metromax.model.RecentFix
import ir.metromax.planner.GuidedWay
import ir.metromax.schedule.ScheduleAdvisor
import ir.metromax.schedule.ServiceDays
import ir.metromax.schedule.TehranClock
import ir.metromax.schedule.Timetable
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.LineBadges
import ir.metromax.ui.components.LocalReducedMotion
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.rememberNow
import ir.metromax.ui.components.rememberMapPosition
import ir.metromax.ui.map.MapGeometry
import ir.metromax.ui.map.MetroMap
import ir.metromax.ui.map.StationFocus
import ir.metromax.ui.map.rememberBaseMap
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.trip.WayOnMap
import ir.metromax.data.settings.shown
import ir.metromax.data.settings.shownSecondary

@Composable
internal fun LiveMap(
    state: TrackingState,
    all: MetroNetwork,
    metro: MetroNetwork,
    timetable: Timetable?,
    advisor: ScheduleAdvisor?,
    plane: MapPlane,
    pro: Boolean,
    /** "Set as destination" on a station, with the phone's position when nothing is tracked. */
    onSetDestination: (Int, GpsFix?) -> Unit,
    modifier: Modifier = Modifier,
    /** The walk and bus of the ride being followed. */
    guided: GuidedWay? = null,
    offline: Boolean = false,
    /** A station found with the board's search: centred and opened (its card), like a tap on it. */
    focus: StationFocus? = null,
    /** Lines not open yet: drawn greyed with a "closed" sign on the metro map, nothing more. */
    closed: MetroNetwork? = null,
    guide: GuideData? = null,
    onGuideNeeded: () -> Unit,
) {
    val hasBrt = all.lines.size != metro.lines.size
    var layers by rememberSaveable(stateSaver = LiveLayersSaver) { mutableStateOf(LiveLayers()) }
    // The GPS found a BRT stop: show the BRT layer, with the stop's pulsing dot.
    val atBrtStop = state.brtStopId != null
    LaunchedEffect(atBrtStop, guided?.id) {
        if (atBrtStop && guided == null) layers = layers.showBus()
    }
    val showWay = state.trackingOn || offline
    val rideLines = remember(guided, showWay) {
        guided?.takeIf { showWay }?.way?.rides.orEmpty().mapTo(HashSet()) { it.lineId }
    }
    LaunchedEffect(guided?.id) { guided?.let { layers = layers.walking(it.id) } }
    val stationFound = state.trackingOn && (state.estimate.stationId != null || atBrtStop)
    LaunchedEffect(state.trackingOn, stationFound) {
        layers = layers.tracking(state.trackingOn)
        if (stationFound) layers = layers.stationFound(trainsAllowed = pro)
    }
    val brtOn = hasBrt && layers.brt
    val cityOn = layers.city
    val trainsOn = layers.showsTrains(pro && !offline, timetable != null && !timetable.isEmpty)
    // The plain map is gone: it is always the real metro (true bends); the street map is the optional layer.
    val realMap = true
    val baseMap by rememberBaseMap(plane.city, enabled = cityOn)
    val network = when {
        brtOn -> all
        rideLines.isNotEmpty() -> remember(all, metro, rideLines) {
            all.forLines(rideLines + metro.lineById.keys)
        }
        else -> metro
    }
    val mapNetwork = remember(network, closed) {
        if (closed != null) network.withClosed(closed) else network
    }
    val closedOnly = remember(network, closed) {
        closed?.stations?.map { it.id }?.filter { network.stationById[it] == null }?.toSet()
            .orEmpty()
    }
    val geometry = remember(mapNetwork, realMap, plane, closed, closedOnly) {
        MapGeometry(
            mapNetwork,
            plane,
            realMap,
            closed?.lines?.mapTo(HashSet()) { it.id }.orEmpty(),
            closedOnly
        )
    }
    val initialBounds = remember(geometry) {
        geometry.openTrackBounds().takeIf { geometry.plane.city.map.startStationId == null }
    }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    // The walk (and bus) of a guided ride, while it is followed.
    val drawnWay = remember(guided, geometry, showWay) {
        guided?.takeIf { showWay }?.let { WayOnMap.of(it.way, geometry, it.from, it.to) }
    }
    val trip = state.estimate.trip
    val path = remember(trip, state.mixedRoute) {
        state.mixedRoute?.legs?.flatMapTo(HashSet()) { it.stationIds }
            ?: trip?.plan?.mapTo(HashSet()) { it.stationId }.orEmpty()
    }
    val estimate = state.estimate
    // On a train: we arrived here from the previous station and keep going. Not at the trip's
    // line change or its destination, where the user gets off.
    val transferAt =
        remember(trip, all) { trip?.let { TransferGuide.next(all, it.plan)?.stationId } }
    val riding =
        state.trackingOn && estimate.previousStationId != null && estimate.travelRouteId != null &&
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
    val fixFresh = RecentFix.isUsableIn(fix, plane.city.map, System.currentTimeMillis())
    // Outside a ride the phone's own receiver shows where the user is (owner, Nov 2026), only while this screen is visible.
    val gate = ir.metromax.ui.components.permissions.rememberPermissionGate()
    val context = androidx.compose.ui.platform.LocalContext.current
    val resumed = ir.metromax.ui.components.permissions.rememberResumeTick()
    var grantedNow by remember { mutableStateOf(0) }
    val canLocate = remember(resumed, grantedNow) {
        ir.metromax.util.Permissions.hasLocation(context) && ir.metromax.util.Permissions.isLocationEnabled(context)
    }
    val position = rememberMapPosition(enabled = !state.trackingOn && !offline && canLocate)
    val phoneFix = position.fix
    val phoneFresh = RecentFix.isUsableIn(phoneFix, plane.city.map, System.currentTimeMillis())
    LaunchedEffect(focus) {
        val id = focus?.stationId ?: return@LaunchedEffect
        if (all.isBrtStation(id)) layers = layers.showBus()
        selected = id
    }
    val gpsPoint: Offset? = when {
        offline -> null
        !state.trackingOn -> phoneFix?.takeIf { phoneFresh }
            ?.let { geometry.project(it.lat, it.lon) }

        !cityOn && state.brtStopId != null && geometry.points.containsKey(state.brtStopId) -> geometry.points[state.brtStopId]
        fix != null && fixFresh -> geometry.project(fix.lat, fix.lon)
        else -> null
    }

    Box(modifier) {
        MetroMap(
            network = mapNetwork,
            guide = guide.takeUnless { offline },
            onGuideNeeded = onGuideNeeded.takeUnless { offline },
            geometry = geometry,
            estimate = mapEstimate,
            riding = riding,
            destinationId = state.mixedRoute?.destination ?: trip?.trip?.destinationId,
            pathStations = if (offline) drawnWay?.stations.orEmpty() else path,
            selectedStationId = selected,
            onStationTap = { selected = it.takeIf { it !in closedOnly } },
            modifier = Modifier.fillMaxSize(),
            timetable = timetable,
            ownTrain = ownTrain,
            liveTrainsAllowed = pro && !offline,
            onTrainsLocked = { trainsLocked = true },
            passedStations = passed,
            gpsPoint = gpsPoint,
            showFollow = true,
            requestPosition = if (state.trackingOn || offline || canLocate) null else { start ->
                gate(ir.metromax.ui.components.permissions.PermissionNeed.LOCATION) {
                    grantedNow++
                    start()
                }
            },
            cameraFix = if (state.trackingOn) fix else phoneFix.takeUnless { position.approximate },
            baseMap = baseMap,
            geographicStyle = cityOn,
            onToggleStyle = { layers = layers.toggleCity() },
            brtShown = if (hasBrt) brtOn else null,
            onToggleBrt = { layers = layers.toggleBrt() },
            trainsOn = trainsOn,
            onTrainsToggle = { layers = layers.toggleTrains() },
            focus = focus?.takeIf { it.stationId in geometry.points },
            overlay = drawnWay?.overlay,
            fitBounds = if (offline) drawnWay?.bounds ?: initialBounds else initialBounds,
        )
        if ((trainsLocked || position.approximate) && !offline) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 120.dp, start = 10.dp, end = 10.dp)
            ) {
                Banner(stringResource(when {
                    trainsLocked -> R.string.pro_live_trains_locked
                    position.conflict -> R.string.live_location_conflict
                    else -> R.string.live_location_approximate
                }))
            }
        }
        // A tapped station: its name, lines, "set as destination" and the next trains - over the bottom of the map.
        val station = selected?.let { network.stationById[it] }
        val reduced = LocalReducedMotion.current
        AnimatedContent(
            targetState = station.takeUnless { offline },
            modifier = Modifier.align(Alignment.BottomCenter),
            contentAlignment = Alignment.BottomCenter,
            transitionSpec = {
                if (reduced) EnterTransition.None togetherWith ExitTransition.None
                else ((fadeIn(tween(180)) + slideInVertically(tween(250)) { it / 5 }) togetherWith
                        (fadeOut(tween(100)) + slideOutVertically(tween(150)) { it / 8 })).using(
                    null
                )
            },
            label = "station details",
        ) { station ->
            if (station != null) Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
                    .padding(start = 8.dp, end = 8.dp, bottom = 72.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                station.shown(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Medium
                            )
                            station.shownSecondary()?.let { other ->
                                Text(
                                    other,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        LineBadges(network.linesOf(station.id), 26)
                    }
                    ir.metromax.ui.components.PlatformDirection(network, station.id)
                    // Metro and BRT stations both open the same destination action.
                    FlowRow(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Button(
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MetroYellow,
                                contentColor = BoardInk
                            ),
                            shape = MaterialTheme.shapes.medium,
                            onClick = {
                                onSetDestination(
                                    station.id,
                                    phoneFix.takeIf { !state.trackingOn && phoneFresh }); selected =
                                null
                            },
                        ) {
                            Text(stringResource(R.string.map_set_destination))
                        }
                        OutlinedButton(onClick = {
                            selected = null
                        }) { Text(stringResource(R.string.map_close)) }
                    }
                }
                // Next trains at the tapped station (from the timetable, also without tracking).
                // A ticking clock keeps the "arriving in N min" counts falling while the station is open.
                if (advisor != null && !network.isBrtStation(station.id)) {
                    val now by rememberNow(5_000)
                    val nowS = TehranClock.secondOfDay(now)
                    val departures = remember(station.id, nowS / 15) {
                        advisor.departuresAt(
                            station.id,
                            ServiceDays.at(now)
                        )
                    }
                    DeparturesCard(
                        departures,
                        nowS,
                        network,
                        stringResource(R.string.sched_departures)
                    )
                }
            }
        }
    }
}

private val LiveLayersSaver = listSaver<LiveLayers, Any>(
    save = {
        listOf(
            it.brt,
            it.city,
            it.trains,
            it.riding,
            it.found,
            it.trainsChosen,
            it.wayId
        )
    },
    restore = {
        LiveLayers(
            it[0] as Boolean,
            it[1] as Boolean,
            it[2] as Boolean,
            it[3] as Boolean,
            it[4] as Boolean,
            it[5] as Boolean,
            it[6] as Long
        )
    },
)
