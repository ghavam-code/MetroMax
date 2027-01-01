package ir.metromax.ui.map

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ir.metromax.data.guide.GuideData
import ir.metromax.engine.Estimate
import ir.metromax.model.MetroNetwork
import ir.metromax.schedule.ServiceDays
import ir.metromax.schedule.TehranClock
import ir.metromax.schedule.Timetable
import ir.metromax.schedule.TrainMatch
import ir.metromax.ui.components.LocalReducedMotion
import ir.metromax.ui.components.rememberNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext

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
    /** Where the GPS says the user is (the world), pulsing apart from "you are here": the position itself on
     *  the city map, the BRT stop it is at on the schematic one. */
    gpsPoint: Offset? = null,
    requestPosition: ((() -> Unit) -> Unit)? = null,
    showFollow: Boolean = false,
    cameraFix: ir.metromax.model.GpsFix? = null,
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
    guide: GuideData? = null,
    onGuideNeeded: (() -> Unit)? = null,
) {
    val geographic = !geometry.isSchematic
    val density = LocalDensity.current
    var controlBounds by remember { mutableStateOf(Rect.Zero) }
    val haloScreen = with(density) { (MARKER_DOT + HALO_GROW).toPx() }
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
    var onScreen by remember { mutableStateOf(true) }
    val trains = rememberTrainPositions(timetable, geometry, showTrains && onScreen && !hideNetwork)

    // The marker moves with time only on a train (or with our train known): only then a clock,
    // once a second and only while visible. Otherwise nothing on the map changes by itself.
    val clocked = riding || ownTrain != null
    val now = if (clocked) rememberNow(1_000).value else 0L
    // Our train where its timetable plus the measured delay puts it.
    val ownPosition = ownTrain?.let { m ->
        timetable?.positionOf(m.train, TehranClock.secondOfDay(now) - m.delayS)
            ?.let {
                geometry.pointBetween(
                    m.train.lineId,
                    it.fromStation,
                    it.toStation,
                    it.fraction
                )
            }
    }
    val runMillis = ownTrain?.train?.let { t ->
        val a = estimate.stationId?.let(t::timeAt)
        val b = estimate.nextStationId?.let(t::timeAt)
        if (a != null && b != null && b > a) (b - a) * 1000L else null
    } ?: MapGeometry.DEFAULT_HOP_MS
    val markerPoint = geometry.markerPosition(estimate, now, riding, runMillis)
    val markerTarget = markerPoint?.position
    val hasMarker = markerTarget != null
    // The yellow marker keeps its own animation even when the camera follows the orange dot.
    val followTarget = markerTarget?.takeIf { it.x.isFinite() && it.y.isFinite() }
    val orange = gpsPoint?.takeIf { it.x.isFinite() && it.y.isFinite() }
    var fresh by remember(cameraFix, view.follow, onScreen) {
        mutableStateOf(FollowFix.remaining(cameraFix, android.os.SystemClock.elapsedRealtimeNanos()) > 0)
    }
    LaunchedEffect(cameraFix, view.follow, onScreen, orange != null) {
        if (onScreen && orange != null) {
            val left = FollowFix.remaining(cameraFix, android.os.SystemClock.elapsedRealtimeNanos())
            if (left > 0) delay(left)
            fresh = false
        }
    }
    val cameraChoice = FollowFix.camera(orange != null, followTarget != null, fresh,
        cameraFix?.timeMillis ?: 0L, estimate.timeMillis)
    val orangeTarget = orange?.takeIf { cameraChoice == FollowFix.Target.ORANGE }
    val hasFollow = cameraChoice != FollowFix.Target.HOLD
    // Glide between positions, but jump straight to the first fix and across long gaps (the GPS
    // to the metro marker when entering a station): no sweep across the city.
    val markerAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var markerShown by remember { mutableStateOf(false) }
    LaunchedEffect(followTarget) {
        when {
            followTarget == null -> markerShown = false
            !markerShown || (markerAnim.value - followTarget).getDistance() > 3_000f -> {
                markerAnim.snapTo(followTarget); markerShown = true
            }

            else -> markerAnim.animateTo(followTarget, tween(900, easing = LinearEasing))
        }
    }
    // markerAnim.value is read only while drawing: a gliding marker redraws, it never recomposes.

    val fitScale = remember(view.size, geometry) { fitScale(geometry.bounds, view.size) }
    // The city's own opening view (CityMap): Tehran a square in its centre, the others their whole network.
    val cityMap = cityKey.map
    val startAt = cityMap.startStationId?.let { geometry.points[it] }
    val startScale = cityMap.startScale
    val coreScale = remember(view.size, geometry, fitBounds) {
        fitScale(
            fitBounds ?: geometry.coreBounds,
            view.size
        )
    }
    // The scale at which names can be read.
    val readableScale = with(density) { COMFORT_NAME_HEIGHT.toPx() } / WORLD_NAME_HEIGHT
    fun openIfNeeded() {
        if (!mapReadyToOpen(view.scale, view.size, coreScale)) return
        view.open(
            openingView(
                view.size,
                windowHeight,
                view.canvasTop,
                geographic,
                view.showNames,
                fitBounds,
                geometry.bounds,
                geometry.coreBounds,
                startAt,
                startScale,
                fitScale,
                coreScale,
                readableScale,
            ),
        )
    }
    openIfNeeded()
    // Size often arrives after the first composition. Open again from an effect so a map that
    // stayed at scale 0 (zoom and pan then do nothing) is fitted as soon as the card is laid out.
    LaunchedEffect(view.size, coreScale, fitBounds, cityKey, geographic) { openIfNeeded() }
    var fittedSize by remember(view) { mutableStateOf(Size.Zero) }
    LaunchedEffect(view.size) {
        val size = view.size
        if (size.width <= 0f || size.height <= 0f) return@LaunchedEffect
        if (mapSizeChanged(fittedSize, size) && view.scale > 0f) {
            view.refit()
            openIfNeeded()
        }
        fittedSize = size
    }
    // In follow mode the marker is kept in the centre; otherwise the user's pan applies.
    // A function, called while drawing and in gestures, so it reads the latest values.
    val markerVisible by rememberUpdatedState(hasFollow)
    val cameraGps by rememberUpdatedState(orangeTarget)
    var lastTarget by remember(view, cityKey) { mutableStateOf<Offset?>(null) }
    LaunchedEffect(orangeTarget, followTarget, view.follow) {
        if (view.follow) (orangeTarget ?: followTarget)?.let { lastTarget = it }
    }
    val offsetNow: () -> Offset = {
        val retained = lastTarget
        val target = when {
            cameraGps != null -> cameraGps
            markerVisible && followTarget != null -> markerAnim.value
            else -> retained
        }
        if (view.follow && target != null && view.scale > 0f) followOffset(
            target,
            view.scale,
            view.size
        ) else view.offset
    }

    val scope = rememberCoroutineScope()
    val motion = remember(view, cityKey) { CameraMotion(view, scope) }
    val reduced by rememberUpdatedState(LocalReducedMotion.current)
    DisposableEffect(motion) { onDispose { motion.stop() } }
    val cameraOffset = { motion.frame?.offset ?: offsetNow() }
    var locate by remember(view, cityKey) { mutableIntStateOf(0) }
    // A one-shot request can wait for permission and the first fix without enabling follow.
    LaunchedEffect(locate) {
        if (locate != 0) {
            delay(LOCATE_TIMEOUT_MS)
            locate = 0
        }
    }
    val cameraScale = { motion.frame?.scale ?: view.scale }

    // Zooming out stops at the whole network: nothing beyond it is drawn.
    // How far a pan may go: the network and (city map) the city's own box (CityMap), the same rule for every city.
    // Not the borders: Tehran's include both provinces, and a pan could run far into empty Alborz.
    val panBounds = remember(geometry, cityMap, geographic) {
        if (geographic) unionOf(geometry.bounds, cityBox(geometry)) else geometry.bounds
    }
    // The visible dot is already filtered by LiveMap. Centering it once does not enable continuous following.
    val locateTarget = orangeTarget ?: followTarget ?: orange
    LaunchedEffect(locate, locateTarget, view.scale > 0f) {
        val target = locateTarget
        if (locate != 0 && target != null && view.scale > 0f) {
            locate = 0
            view.releaseHold()
            motion.move(offsetNow, reduced) {
                view.offset = followOffset(target, view.scale, view.size)
            }
        }
    }
    // A station asked for (the live screen's search): centred, zoomed in enough to read its name.
    LaunchedEffect(focus, view.scale > 0f) {
        val target = focus?.let { geometry.points[it.stationId] } ?: return@LaunchedEffect
        motion.move(offsetNow, reduced, duration = 580, highlight = target) {
            view.focusOn(target, readableScale, panBounds)
        }
    }
    // The city map zooms down to the streets (a few metres a pixel).
    val maxScale = if (geographic) GEO_MAX_SCALE else fitScale * 90f
    val followScale = if (geographic) GEO_FOLLOW_SCALE else fitScale * FOLLOW_ZOOM
    // The city map zooms out over the whole box of its streets, not just the network (a small one would fill the screen).
    val panBoxScale = remember(view.size, panBounds) { fitScale(panBounds, view.size) }
    val limits = ViewLimits(minZoom(geographic, fitScale, panBoxScale), maxScale, panBounds)
    var touching by remember(view) { mutableStateOf(false) }
    // Press and release can share one frame, so the final Boolean alone can miss a whole gesture.
    var releases by remember(view) { mutableIntStateOf(0) }
    LaunchedEffect(view.followEnabled, view.follow, touching, releases, hasFollow, onScreen, motion.frame != null) {
        if (view.followEnabled && !view.follow && !touching && hasFollow && onScreen && motion.frame == null) {
            delay(FOLLOW_IDLE_MS)
            motion.move(offsetNow, reduced) { view.follow = true }
        }
    }
    // Gesture handlers are installed once; read the latest limits through this.
    val currentLimits by rememberUpdatedState(limits)

    // Switching between the maps: refit the new one and keep the user's position on screen.
    var shownStyle by remember { mutableStateOf(geographic) }
    LaunchedEffect(geographic) {
        if (shownStyle != geographic) {
            motion.stop(); shownStyle = geographic; view.refit(); openIfNeeded()
        }
    }

    // First fix of the position: zoom in on it.
    LaunchedEffect(hasFollow, fitScale) {
        if (hasFollow && view.follow && fitScale > 0f) view.zoomInTo(followScale)
    }

    // Names measured once and placed off the main thread; the roads drawn into a picture once the view settles.
    val emphasiseMetro = brtShown == true && view.showNames
    val labels = rememberMapLabels(network, geometry, emphasiseMetro)
    val nameCache = remember(labels, geometry, view.size, density, colors) { NameDrawCache() }
    val baseImage by rememberBaseImage(
        baseMap,
        geographic,
        { view.size },
        { view.scale },
        offsetNow
    )
    val tints = remember(network, geometry, colors) {
        geometry.points.keys.associateWith { nameplateTint(network, colors, it) }
    }
    // Move one composited map surface on drags. Cap the extra margin on large displays.
    val pad = (minOf(view.size.width, view.size.height) * 0.22f).toInt().coerceAtMost(200)
    fun recordingNow(): Float =
        motion.frame?.let { recordingScale(it.scale, motion.minimum) } ?: view.scale
    val moving by remember(motion) { derivedStateOf { motion.frame != null } }
    // Last recording. Draw lambdas read only these, never the live camera, so a pan
    // inside the pad only updates the graphicsLayer transform.
    var recordedScale by remember { mutableFloatStateOf(0f) }
    var recordedOffset by remember { mutableStateOf(Offset.Zero) }
    var recordedClip by remember { mutableStateOf(Rect.Zero) }
    var recordedZoom by remember { mutableFloatStateOf(1f) }
    // The Offscreen layer only watches the camera. A BRT, city, name or path change
    // that leaves the camera still must still rebuild the recorded picture.
    val recordedContent = remember(
        geometry, network, baseImage, labels, view.showNames, hideNetwork, geographic,
        showTrains, overlay, pathStations, destinationId, selectedStationId, passedStations,
    ) { Any() }
    fun paddedAnchor(): Offset {
        val rec = recordingNow()
        val zoom = if (rec > 0f) cameraScale() / rec else 1f
        val center = Offset(view.size.width / 2, view.size.height / 2)
        val camera = center + (cameraOffset() - center) / zoom
        if (rec != recordedScale) return camera
        val inset = Offset(pad.toFloat(), pad.toFloat())
        return sharedAnchor(recordedOffset - inset, camera, pad.toFloat())
    }
    fun captureRecorded() {
        val rec = recordingNow()
        if (rec <= 0f || view.size.width <= 0f || view.size.height <= 0f) return
        val zoom = cameraScale() / rec
        val o0 = paddedAnchor() + Offset(pad.toFloat(), pad.toFloat())
        val delta = cameraOffset() - o0 * zoom + Offset(pad.toFloat(), pad.toFloat())
        val clip = LabelScreenFit.visibleClip(
            pad.toFloat(), if (zoom == 0f || !zoom.isFinite()) 1f else zoom, delta, view.size.width, view.size.height
        )
        if (rec == recordedScale && o0 == recordedOffset && clip == recordedClip) return
        recordedScale = rec
        recordedOffset = o0
        recordedZoom = if (zoom == 0f || !zoom.isFinite()) 1f else zoom
        recordedClip = clip
    }
    // Reading the camera once per anchor avoids a second observer and debounce job on every drag.
    LaunchedEffect(view, motion, pad, view.size) {
        snapshotFlow { paddedAnchor() to recordingNow() }
            .collect { captureRecorded() }
    }
    Box(modifier.onGloballyPositioned { c ->
        onScreen = c.boundsInWindow().let { it.width > 0f && it.height > 0f }
    }) {
        Box(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(view) {
                    try {
                        awaitPointerEventScope {
                            while (true) {
                                val pressed = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                                if (touching && !pressed) releases++
                                touching = pressed
                            }
                        }
                    } finally {
                        touching = false
                    }
                }
                .onSizeChanged { view.size = Size(it.width.toFloat(), it.height.toFloat()) }
                .onGloballyPositioned { view.canvasTop = it.positionInWindow().y }
                .pointerInput(geometry, view, motion) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        motion.stop()
                        view.panZoom(centroid, pan, zoom, offsetNow(), currentLimits)
                    }
                }
                .pointerInput(geometry, view, motion) {
                    detectTapGestures(onDoubleTap = { tap ->
                        motion.stop()
                        motion.move(offsetNow, reduced) {
                            view.doubleTap(
                                tap,
                                offsetNow(),
                                currentLimits
                            )
                        }
                    }) { tap ->
                        motion.stop()
                        val radius = with(density) { 28.dp.toPx() }
                        val hit = geometry.points.minByOrNull { (_, p) ->
                            (p * view.scale + offsetNow() - tap).getDistance()
                        }
                            ?.takeIf { (_, p) -> (p * view.scale + offsetNow() - tap).getDistance() <= radius }
                        if (hit == null) onWorldTap?.invoke((tap - offsetNow()) / view.scale)
                        onStationTap(hit?.key)
                    }
                }
                .layout { measurable, constraints ->
                    val width = constraints.maxWidth
                    val height = constraints.maxHeight
                    val layer =
                        measurable.measure(Constraints.fixed(width + 2 * pad, height + 2 * pad))
                    layout(width, height) { layer.place(-pad, -pad) }
                }
                .graphicsLayer {
                    recordedContent
                    val rec = recordedScale
                    val zoom = if (rec > 0f) cameraScale() / rec else 1f
                    val delta =
                        cameraOffset() - recordedOffset * zoom + Offset(pad.toFloat(), pad.toFloat())
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = zoom
                    scaleY = zoom
                    compositingStrategy = CompositingStrategy.Offscreen
                    translationX = delta.x
                    translationY = delta.y
                },
        ) {
            Canvas(Modifier
                .fillMaxSize()
                .graphicsLayer {}) {
                if (recordedScale <= 0f) return@Canvas
                val o0 = recordedOffset
                val detail = (recordedScale * DETAIL_DISTANCE_M / 40.dp.toPx()).coerceIn(0.35f, 1f)
                val lineWidth = 5.dp.toPx() * detail.coerceAtLeast(0.6f)
                val brtDash =
                    PathEffect.dashPathEffect(floatArrayOf(lineWidth * 2.2f, lineWidth * 1.4f))
                val namesAboveTrains = view.showNames && ((showTrains && !hideNetwork) || overlay != null)
                // Live camera is applied by the layer transform. When names sit on their own
                // layer, a settle that only refits names must not rebuild tracks and stations.
                val clip = if (namesAboveTrains) Rect(0f, 0f, size.width, size.height)
                else recordedClip.takeIf { it.width > 0f && it.height > 0f }
                    ?: Rect(0f, 0f, size.width, size.height)
                val avoid = if (namesAboveTrains) emptyList() else labelAvoid(
                    clip, recordedZoom, recordedScale, o0, controlBounds, haloScreen, gpsPoint, followTarget, null
                )
                drawMap(
                    MapFrame(
                        network,
                        geometry,
                        colors,
                        recordedScale,
                        o0,
                        size,
                        geographic,
                        hideNetwork,
                        pathStations,
                        estimate,
                        destinationId,
                        selectedStationId,
                        passedStations,
                        hasMarker,
                        tints,
                        baseMap,
                        baseImage,
                        borders,
                        labels,
                        view.showNames,
                        detail,
                        lineWidth,
                        brtDash,
                        overlay,
                        clip,
                        drawNames = !namesAboveTrains,
                        drawPlaces = !view.showNames || hideNetwork,
                        avoid = avoid,
                        nameCache = nameCache,
                    ),
                )
            }

            // Read the three-second clock in this draw scope alone. The map stays recorded.
            if (recordedScale > 0f && ((showTrains && !hideNetwork) || overlay != null)) {
                Canvas(Modifier
                    .fillMaxSize()
                    .graphicsLayer {}) {
                    val offset = recordedOffset
                    if (showTrains && !hideNetwork) drawTrains(
                        trains.value,
                        ownTrain,
                        network,
                        recordedScale,
                        offset,
                        colors.surface
                    )
                    if (overlay != null) drawOverlay(
                        overlay,
                        recordedScale,
                        offset,
                        colors,
                        labels.textMeasurer
                    )
                }
                // Names stay above the trains and are recorded with the map: a train tick
                // must not rebuild every name, and a passing arrow must not shove a name.
                if (view.showNames) {
                    Canvas(Modifier
                        .fillMaxSize()
                        .graphicsLayer {}) {
                        val offset = recordedOffset
                        val clip = recordedClip.takeIf { it.width > 0f && it.height > 0f }
                            ?: Rect(0f, 0f, size.width, size.height)
                        val detail = (recordedScale * DETAIL_DISTANCE_M / 40.dp.toPx()).coerceIn(0.35f, 1f)
                        val lineWidth = 5.dp.toPx() * detail.coerceAtLeast(0.6f)
                        val brtDash =
                            PathEffect.dashPathEffect(floatArrayOf(lineWidth * 2.2f, lineWidth * 1.4f))
                        val avoid = labelAvoid(
                            clip, recordedZoom, recordedScale, offset, controlBounds, haloScreen,
                            gpsPoint, followTarget,
                            null,
                        )
                        drawPlacedNames(
                            MapFrame(
                                network, geometry, colors, recordedScale, offset, size, geographic,
                                hideNetwork, pathStations, estimate, destinationId, selectedStationId,
                                passedStations, hasMarker, tints, baseMap, baseImage, borders, labels,
                                view.showNames, detail, lineWidth, brtDash, overlay, clip,
                                drawPlaces = true,
                                avoid = avoid,
                                nameCache = nameCache,
                            )
                        )
                    }
                }
            }

        }

        // Clocks tick once a second. They sit in their own transformed layer so a tick
        // does not rebuild the recorded map, names or trains.
        if (onScreen && recordedScale > 0f && showTrains && timetable != null && !hideNetwork) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .layout { measurable, constraints ->
                        val width = constraints.maxWidth
                        val height = constraints.maxHeight
                        val layer =
                            measurable.measure(Constraints.fixed(width + 2 * pad, height + 2 * pad))
                        layout(width, height) { layer.place(-pad, -pad) }
                    }
                    .graphicsLayer {
                        val rec = recordedScale
                        val zoom = if (rec > 0f) cameraScale() / rec else 1f
                        val delta =
                            cameraOffset() - recordedOffset * zoom + Offset(pad.toFloat(), pad.toFloat())
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = zoom
                        scaleY = zoom
                        translationX = delta.x
                        translationY = delta.y
                    },
            ) {
                TerminalClockLayer(
                    timetable,
                    network,
                    geometry,
                    labels.takeIf { view.showNames },
                    recordedScale,
                    recordedOffset,
                    gpsPoint,
                    clip = recordedClip,
                )
            }
        }

        if (motion.arrival != null) {
            Canvas(Modifier
                .fillMaxSize()
                .clipToBounds()
                .graphicsLayer {}) {
                val point = motion.arrival ?: return@Canvas
                val t = motion.ripple
                drawCircle(
                    colors.primary.copy(alpha = 0.65f * (1f - t)), (13 + 28 * t).dp.toPx(),
                    point * cameraScale() + cameraOffset(), style = Stroke(2.dp.toPx())
                )
            }
        }

        // Layer 2: our train and "you are here". Only this small layer animates every frame.
        if (view.scale > 0f && (hasMarker || ownPosition != null || gpsPoint != null)) {
            // Pulsing while it means something - on the move or just arrived; still otherwise.
            val pulsing =
                riding || (estimate.arrivedAtMillis > 0 && System.currentTimeMillis() - estimate.arrivedAtMillis < PULSE_AFTER_ARRIVAL_MS)
            MarkerLayer(
                scaleNow = cameraScale,
                offsetNow = cameraOffset,
                marker = { markerAnim.value },
                hasMarker = hasMarker,
                pulsing = pulsing && onScreen,
                heading = markerPoint?.direction ?: Offset.Zero,
                ownPosition = ownPosition,
                ownColor = ownTrain?.let {
                    network.lineById[it.train.lineId]?.color?.let { c ->
                        Color(
                            c.toInt()
                        )
                    }
                },
                dot = colors.primary,
                gpsPoint = gpsPoint,
            )
        }

        if (guide == null && onGuideNeeded != null && !hideNetwork && !moving) {
            LaunchedEffect(view, density, onGuideNeeded) {
                snapshotFlow { discoveryVisible(view.scale, density.density) }.first { it }
                onGuideNeeded()
            }
        }
        if (guide != null && !hideNetwork && !moving) {
            DiscoveryLayer(guide, network, geometry, labels, view, offsetNow)
        }
        MapButtons(
            showNames = view.showNames,
            showTrains = trainsWanted,
            follow = view.followEnabled && requestPosition == null,
            hasFollow = showFollow || hasFollow || requestPosition != null,
            hasTimetable = timetable != null && !timetable.isEmpty,
            liveTrainsAllowed = liveTrainsAllowed,
            brtShown = brtShown,
            geographicStyle = geographicStyle,
            onZoom = { k -> motion.move(offsetNow, reduced) { view.zoom(k, offsetNow(), limits) } },
            onFit = {
                motion.move(offsetNow, reduced, 440) {
                    view.fitAll(
                        fitScale,
                        geometry.bounds
                    )
                }
            },
            // Turning names on while zoomed far out: zoom in until they can be read.
            onToggleNames = {
                motion.move(offsetNow, reduced) {
                    view.toggleNames(
                        readableScale,
                        offsetNow(),
                        limits,
                        geometry.points.values,
                    )
                }
            },
            onToggleBrt = onToggleBrt,
            onTrainsToggle = {
                val turningOn = !trainsOn
                onTrainsToggle()
                // As the names button: switched on while zoomed far out, the map zooms in until they can be seen.
                if (turningOn && liveTrainsAllowed) motion.move(
                    offsetNow,
                    reduced
                ) {
                    view.keepStationsInView(geometry.points.values, offsetNow(), limits)
                    view.zoomToReadable(readableScale, offsetNow(), limits)
                }
            },
            onTrainsLocked = onTrainsLocked,
            onToggleStyle = onToggleStyle,
            onControls = { if (it != controlBounds) controlBounds = it },
            onLocate = {
                if (requestPosition != null) requestPosition { locate++ } else locate++
            },
            onFollow = {
                if (requestPosition != null) {
                    requestPosition {
                        view.releaseHold()
                        view.followEnabled = true
                        view.follow = true
                    }
                } else {
                    view.releaseHold()
                    view.followEnabled = !view.followEnabled
                    motion.move(offsetNow, reduced) {
                        view.offset = offsetNow()
                        view.follow = view.followEnabled
                        if (view.follow) view.zoomInTo(followScale)
                    }
                }
            },
        )
    }
}

private const val LOCATE_TIMEOUT_MS = 15_000L

/** Button rail, GPS halo, "you are here" halo and train arrows, in the padded canvas. */
private fun labelAvoid(
    clip: Rect,
    zoom: Float,
    scale: Float,
    offset: Offset,
    controls: Rect,
    haloScreen: Float,
    gpsPoint: Offset?,
    marker: Offset?,
    trains: List<ProjectedTrain>?,
): List<Rect> {
    val z = if (zoom == 0f || !zoom.isFinite()) 1f else zoom
    val boxes = ArrayList<Rect>(8)
    if (controls.width > 0f && controls.height > 0f) {
        boxes += Rect(
            clip.left + controls.left / z,
            clip.top + controls.top / z,
            clip.left + controls.right / z,
            clip.top + controls.bottom / z,
        )
    }
    val halo = haloScreen / z
    gpsPoint?.let { boxes += markHaloBox(it * scale + offset, halo) }
    marker?.let { boxes += markHaloBox(it * scale + offset, halo) }
    if (trains != null) {
        val r = 12f * z.coerceAtLeast(0.5f)
        for (item in trains) {
            boxes += markHaloBox(item.point.position * scale + offset, r / z)
        }
    }
    return boxes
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
private fun rememberTrainPositions(
    timetable: Timetable?, geometry: MapGeometry, enabled: Boolean,
): State<List<ProjectedTrain>> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(emptyList<ProjectedTrain>(), enabled, timetable, lifecycle, geometry) {
        if (enabled && timetable != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                value = withContext(Dispatchers.Default) {
                    timetable.positions(ServiceDays.at(now)).mapNotNull { pos ->
                        geometry.pointBetween(
                            pos.train.lineId,
                            pos.fromStation,
                            pos.toStation,
                            pos.fraction
                        )
                            ?.let { ProjectedTrain(pos, it) }
                    }
                }
                delay(3_000)
            }
        }
        value = emptyList()
    }
}
