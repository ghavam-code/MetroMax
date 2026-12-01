package ir.metromax.ui.map

import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import ir.metromax.ui.components.rememberNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ir.metromax.engine.Estimate
import ir.metromax.schedule.TrainMatch
import ir.metromax.schedule.ServiceDays
import ir.metromax.schedule.TehranClock
import ir.metromax.schedule.Timetable
import ir.metromax.schedule.TrainPosition
import ir.metromax.model.MetroNetwork
import kotlinx.coroutines.delay

/**
 * Offline metro map: lines at their real geographic positions, pinch-zoom, pan,
 * tap on a station, and a pulsing "you are here" marker that glides between stations.
 */
@Composable
fun MetroMap(
    network: MetroNetwork,
    geometry: MapGeometry,
    estimate: Estimate,
    /** The user is on a train (not waiting on a platform or walking to a transfer). */
    riding: Boolean,
    destinationId: Int?,
    pathStations: Set<Int>,
    selectedStationId: Int?,
    onStationTap: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    /** Official timetable: lets the map show every scheduled train (toggle). */
    timetable: Timetable? = null,
    /** The scheduled train the user rides (with its delay), drawn highlighted. */
    ownTrain: TrainMatch? = null,
    /** Stations the train ran through without stopping on this ride. */
    passedStations: Set<Int> = emptySet(),
    /** Live movement of all trains is a Pro feature; [onTrainsLocked] explains it otherwise. */
    liveTrainsAllowed: Boolean = true,
    onTrainsLocked: () -> Unit = {},
    /** BRT layer shown (null: the data has no BRT, no button). */
    brtShown: Boolean? = null,
    onToggleBrt: () -> Unit = {},
    /** Metro layer shown (null: no button). The layers are M, B and the city map; each is its own switch. */
    metroShown: Boolean? = null,
    onToggleMetro: () -> Unit = {},
    /** Where the GPS says the user is (the world), pulsing apart from "you are here": the position itself on
     *  the city map, the BRT stop it is at on the schematic one. */
    gpsPoint: Offset? = null,
    /** The roads under the metro (geographic map only). */
    baseMap: BaseMap? = null,
    /** True = the city map, false = the schematic one; null: no choice offered. */
    geographicStyle: Boolean? = null,
    onToggleStyle: () -> Unit = {},
    /** A tap on empty map (not on a station): the world point, for choosing a place on the map. */
    onWorldTap: ((Offset) -> Unit)? = null,
    /** Draw no lines, stations or names: the city map alone (no metro, no BRT switched on). */
    hideNetwork: Boolean = false,
    /** Live trains on/off: kept by the caller, so it can tie them to the metro switch. */
    trainsOn: Boolean = false,
    onTrainsToggle: () -> Unit = {},
    /** A station to centre the map on (each new request, even of the same station, moves the map). */
    focus: StationFocus? = null,
    /** A planned way drawn over the map, and the part of the world to fit when it opens (a trip's way, not the whole city). */
    overlay: MapOverlay? = null,
    fitBounds: Rect? = null,
    /** What the person sees (zoom, position, following, names) and how gestures change it. */
    viewState: MapViewState = rememberMapViewState(),
) {
    val geographic = !geometry.isSchematic
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val view = viewState
    val windowHeight = LocalView.current.height
    // Another city (Settings) is another set of stations: the view is fitted afresh.
    val cityKey = geometry.plane.city
    view.showCity(cityKey)
    val borders by rememberBorders(geometry.plane)
    // Shown at every zoom, drawn at the map's scale (they shrink when zoomed out, like the names).
    val trainsWanted = trainsOn && liveTrainsAllowed
    val showTrains = trainsWanted
    val trains = rememberTrainPositions(timetable, showTrains)

    // The marker moves with time only on a train (or with our train known): only then a clock,
    // once a second and only while visible. Otherwise nothing on the map changes by itself.
    val clocked = riding || ownTrain != null
    val now = if (clocked) rememberNow(1_000).value else 0L
    // Our train where its timetable plus the measured delay puts it.
    val ownPosition = ownTrain?.let { m ->
        timetable?.positionOf(m.train, TehranClock.secondOfDay(now) - m.delayS)
            ?.let { geometry.pointBetween(m.train.lineId, it.fromStation, it.toStation, it.fraction) }
    }
    val runMillis = ownTrain?.train?.let { t ->
        val a = estimate.stationId?.let(t::timeAt)
        val b = estimate.nextStationId?.let(t::timeAt)
        if (a != null && b != null && b > a) (b - a) * 1000L else null
    } ?: MapGeometry.DEFAULT_HOP_MS
    val markerPoint = geometry.markerPosition(estimate, now, riding, runMillis)
    val markerTarget = markerPoint?.position
    val hasMarker = markerTarget != null
    // What the view follows: the metro marker, else (outside the metro) the GPS position.
    val followTarget = markerTarget ?: gpsPoint
    val hasFollow = followTarget != null
    // Glide between positions, but jump straight to the first fix and across long gaps (the GPS
    // to the metro marker when entering a station): no sweep across the city.
    val markerAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var markerShown by remember { mutableStateOf(false) }
    LaunchedEffect(followTarget) {
        when {
            followTarget == null -> markerShown = false
            !markerShown || (markerAnim.value - followTarget).getDistance() > 3_000f -> { markerAnim.snapTo(followTarget); markerShown = true }
            else -> markerAnim.animateTo(followTarget, tween(900, easing = LinearEasing))
        }
    }
    // markerAnim.value is read only while drawing: a gliding marker redraws, it never recomposes.

    val fitScale = remember(view.size, geometry) { fitScale(geometry.bounds, view.size) }
    // The city's own opening view (CityMap): Tehran a square in its centre, the others their whole network.
    val cityMap = cityKey.map
    val startAt = cityMap.startStationId?.let { geometry.points[it] }
    val startScale = cityMap.startScale
    val coreScale = remember(view.size, geometry, fitBounds) { fitScale(fitBounds ?: geometry.coreBounds, view.size) }
    // The scale at which names can be read.
    val readableScale = with(density) { COMFORT_NAME_HEIGHT.toPx() } / WORLD_NAME_HEIGHT
    if (view.scale == 0f && coreScale > 0f) {
        view.open(
            openingView(
                view.size, windowHeight, view.canvasTop, geographic, view.showNames, fitBounds, geometry.bounds, geometry.coreBounds,
                startAt, startScale, fitScale, coreScale, readableScale,
            ),
        )
    }
    // In follow mode the marker is kept in the centre; otherwise the user's pan applies.
    // A function, called while drawing and in gestures, so it reads the latest values.
    val markerVisible by rememberUpdatedState(hasFollow)
    val offsetNow: () -> Offset = {
        if (view.follow && markerVisible && view.scale > 0f) followOffset(markerAnim.value, view.scale, view.size) else view.offset
    }

    // Zooming out stops at the whole network: nothing beyond it is drawn.
    // How far a pan may go: the network and (city map) the city's own box (CityMap), the same rule for every city.
    // Not the borders: Tehran's include both provinces, and a pan could run far into empty Alborz.
    val panBounds = remember(geometry, cityMap, geographic) {
        if (geographic) unionOf(geometry.bounds, cityBox(geometry)) else geometry.bounds
    }
    // A station asked for (the live screen's search): centred, zoomed in enough to read its name.
    LaunchedEffect(focus, view.scale > 0f) {
        val target = focus?.let { geometry.points[it.stationId] } ?: return@LaunchedEffect
        view.focusOn(target, readableScale, panBounds)
    }
    // The city map zooms down to the streets (a few metres a pixel).
    val maxScale = if (geographic) GEO_MAX_SCALE else fitScale * 90f
    val followScale = if (geographic) GEO_FOLLOW_SCALE else fitScale * FOLLOW_ZOOM
    // The city map zooms out over the whole box of its streets, not just the network (a small one would fill the screen).
    val panBoxScale = remember(view.size, panBounds) { fitScale(panBounds, view.size) }
    val limits = ViewLimits(minZoom(geographic, fitScale, panBoxScale), maxScale, panBounds)
    // Gesture handlers are installed once; read the latest limits through this.
    val currentLimits by rememberUpdatedState(limits)

    // Switching between the maps: refit the new one and keep the user's position on screen.
    var shownStyle by remember { mutableStateOf(geographic) }
    LaunchedEffect(geographic) {
        if (shownStyle != geographic) { shownStyle = geographic; view.refit() }
    }

    // First fix of the position: zoom in on it.
    LaunchedEffect(hasFollow, fitScale) {
        if (hasFollow && view.follow && fitScale > 0f) view.zoomInTo(followScale)
    }

    // Names measured once and placed off the main thread; the roads drawn into a picture once the view settles.
    val emphasiseMetro = brtShown == true && view.showNames
    val labels = rememberMapLabels(network, geometry, emphasiseMetro)
    val baseImage by rememberBaseImage(baseMap, geographic, { view.size }, { view.scale }, offsetNow)
    // Pulse only while the map is on screen (the live screen scrolls it out of view).
    var onScreen by remember { mutableStateOf(true) }
    Box(modifier.onGloballyPositioned { c -> onScreen = c.boundsInWindow().let { it.width > 0f && it.height > 0f } }) {
        // Layer 1, the map itself: redrawn on pan, zoom or new data - not every frame. Kept as a picture
        // (offscreen): while only the pulsing dot above changes, the GPU shows that picture again instead of
        // re-issuing thousands of lines and names (32 % of a core with tracking on, Nov 2026).
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .onSizeChanged { view.size = Size(it.width.toFloat(), it.height.toFloat()) }
                .onGloballyPositioned { view.canvasTop = it.positionInWindow().y }
                .pointerInput(geometry, view) {
                    detectTransformGestures { centroid, pan, zoom, _ -> view.panZoom(centroid, pan, zoom, offsetNow(), currentLimits) }
                }
                .pointerInput(geometry, view) {
                    detectTapGestures(onDoubleTap = { tap -> view.doubleTap(tap, offsetNow(), currentLimits) }) { tap ->
                        val radius = with(density) { 28.dp.toPx() }
                        val hit = geometry.points.minByOrNull { (_, p) ->
                            (p * view.scale + offsetNow() - tap).getDistance()
                        }?.takeIf { (_, p) -> (p * view.scale + offsetNow() - tap).getDistance() <= radius }
                        if (hit == null) onWorldTap?.invoke((tap - offsetNow()) / view.scale)
                        onStationTap(hit?.key)
                    }
                },
        ) {
            if (view.scale <= 0f) return@Canvas
            val o0 = offsetNow()
            val detail = (view.scale * DETAIL_DISTANCE_M / 40.dp.toPx()).coerceIn(0.35f, 1f)
            val lineWidth = 5.dp.toPx() * detail.coerceAtLeast(0.6f)
            val brtDash = PathEffect.dashPathEffect(floatArrayOf(lineWidth * 2.2f, lineWidth * 1.4f))
            drawMap(
                MapFrame(
                    network, geometry, colors, view.scale, o0, view.size, geographic, hideNetwork, pathStations, estimate, destinationId,
                    selectedStationId, passedStations, hasMarker, ownTrain, trains, baseMap, baseImage, borders, labels, view.showNames,
                    detail, lineWidth, brtDash, overlay,
                ),
            )
        }

        // The countdown to the next train at every terminus, while the live trains are shown (its own layer: it ticks).
        if (view.scale > 0f && showTrains && timetable != null && !hideNetwork) {
            TerminalClockLayer(timetable, network, geometry, labels.takeIf { view.showNames }, view.scale, offsetNow)
        }

        // Layer 2: our train and "you are here". Only this small layer animates every frame.
        if (view.scale > 0f && (hasMarker || ownPosition != null || gpsPoint != null)) {
            // Pulsing while it means something - on the move or just arrived; still otherwise.
            val pulsing = riding || (estimate.arrivedAtMillis > 0 && System.currentTimeMillis() - estimate.arrivedAtMillis < PULSE_AFTER_ARRIVAL_MS)
            MarkerLayer(
                scale = view.scale, offsetNow = offsetNow, marker = { markerAnim.value }, hasMarker = hasMarker, pulsing = pulsing && onScreen,
                heading = markerPoint?.direction ?: Offset.Zero, ownPosition = ownPosition,
                ownColor = ownTrain?.let { network.lineById[it.train.lineId]?.color?.let { c -> Color(c.toInt()) } },
                dot = colors.primary, gpsPoint = gpsPoint,
            )
        }

        MapButtons(
            showNames = view.showNames, showTrains = trainsWanted, follow = view.follow, hasFollow = hasFollow,
            hasTimetable = timetable != null && !timetable.isEmpty, liveTrainsAllowed = liveTrainsAllowed,
            metroShown = metroShown, brtShown = brtShown, geographicStyle = geographicStyle,
            onZoom = { k -> view.zoom(k, offsetNow(), limits) },
            onFit = { view.fitAll(fitScale, geometry.bounds) },
            // Turning names on while zoomed far out: zoom in until they can be read.
            onToggleNames = { view.toggleNames(readableScale, offsetNow(), limits) },
            onToggleMetro = onToggleMetro, onToggleBrt = onToggleBrt,
            onTrainsToggle = {
                val turningOn = !trainsOn
                onTrainsToggle()
                // As the names button: switched on while zoomed far out, the map zooms in until they can be seen.
                if (turningOn && liveTrainsAllowed) view.zoomToReadable(readableScale, offsetNow(), limits)
            },
            onTrainsLocked = onTrainsLocked, onToggleStyle = onToggleStyle,
            onFollow = { view.follow = true; view.zoomInTo(followScale) },
        )
    }
}

/** The box a city's streets were fetched for, on the map's plane: the city map pans no further. */
private fun cityBox(geometry: MapGeometry): Rect {
    val map = geometry.plane.city.map
    val nw = geometry.project(map.north, map.west)
    val se = geometry.project(map.south, map.east)
    return Rect(nw.x, nw.y, se.x, se.y)
}

/**
 * The scheduled position of every train, refreshed every few seconds while [enabled] and the screen is visible,
 * computed off the main thread (a few thousand trips).
 */
@Composable
private fun rememberTrainPositions(timetable: Timetable?, enabled: Boolean): List<TrainPosition> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val trains by produceState(emptyList<TrainPosition>(), enabled, timetable, lifecycle) {
        if (enabled && timetable != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                value = withContext(Dispatchers.Default) { timetable.positions(ServiceDays.at(now)) }
                delay(3_000)
            }
        }
        value = emptyList()
    }
    return trains
}
