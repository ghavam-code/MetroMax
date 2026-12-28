package ir.metromax.ui.trip

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.engine.TripLeg
import ir.metromax.model.GpsFix
import ir.metromax.model.RecentFix
import ir.metromax.model.TransitMode
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.Leg
import ir.metromax.planner.LinkResult
import ir.metromax.planner.Place
import ir.metromax.planner.PlannedWay
import ir.metromax.planner.tripLegs
import ir.metromax.profile.Feature
import ir.metromax.profile.can
import ir.metromax.schedule.TehranClock
import ir.metromax.sensors.currentFix
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.permissions.PermissionNeed
import ir.metromax.ui.components.permissions.rememberPermissionGate
import ir.metromax.util.Permissions
import kotlinx.coroutines.launch
import ir.metromax.data.settings.shown
import ir.metromax.data.settings.AppLocale
import ir.metromax.engine.detection.GpsQuality
import ir.metromax.planner.RecentOrigins

/**
 * Planning a ride: the two ends, the start button right under them, the saved trips and then the preview. Metro
 * station to metro station keeps the tracked trip; anything else is planned over metro, BRT and walking together.
 */
@Composable
internal fun TripPlanning(
    vm: MainViewModel,
    ref: ReferenceData,
    route: RouteView,
    onOpenLive: () -> Unit
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val state by vm.tracking.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    // Planning is for everyone; following the ride (the alarm, the station we are at, the start found by itself) is Pro.
    val canTrack = profile.can(Feature.TRIP_TRACKING)
    // Every visit starts on "one station before" (owner, Dec 2026).
    LaunchedEffect(Unit) { vm.updateSettings { it.copy(alarmStopsBefore = DEFAULT_STOPS_BEFORE) } }
    val locatedByMetro =
        state.trackingOn && state.estimate.knownServing > 0 && state.estimate.stationId != null &&
            state.detection?.mode != TransitMode.BRT
    val context = LocalContext.current
    var problem by remember(places.origin, places.destination) { mutableStateOf<Int?>(null) }
    val automatic =
        gpsOrigin(
            ref, places.destination != null,
            state.gps?.takeIf {
                state.trackingOn && RecentFix.usableOrigin(
                    it,
                    ref.city.map,
                    route.now
                )
            })

    // The origin first, then the destination (owner, Nov 2026: people typed their origin into the first field).
    TripEnds(vm, ref, canTrack)
    if (canTrack) TripAlarmSettings(vm, settings.alarmStopsBefore)

    val network = ref.network
    val accurate = automatic?.takeIf {
        state.detection?.quality?.let { it >= GpsQuality.GOOD } == true
    }
    val origin = places.planningOrigin(accurate ?: state.estimate.stationId?.takeIf { locatedByMetro }
        ?.let(network.stationById::get)?.let(::placeOfStation) ?: automatic)
    val destination = places.destination
    val autoStart = canTrack && places.origin == null && destination != null
    val gate = rememberPermissionGate { problem = R.string.trip_start_needs_gps }
    fun ready(): Boolean {
        problem = when {
            Permissions.isAirplaneMode(context) -> R.string.trip_start_airplane
            !Permissions.isLocationEnabled(context) -> R.string.trip_start_needs_gps
            else -> null
        }
        return problem == null
    }

    val searchStarted by vm.routeSearchStarted.collectAsStateWithLifecycle()
    RouteSearchStatus(vm)
    if (autoStart && searchStarted == null) {
        StartButton(stringResource(R.string.start_tracking)) {
            if (Permissions.isAirplaneMode(context)) problem = R.string.trip_start_airplane
            else gate(PermissionNeed.TRIP) {
                if (ready()) {
                    vm.searchAutomaticTrip(requireNotNull(destination))
                    onOpenLive()
                }
            }
        }
        problem?.let { Banner(stringResource(it)) }
    }
    val start: (destinationId: Int, originId: Int?, guided: GuidedWay?, legs: List<TripLeg>) -> Unit =
        { to, from, guided, legs ->
            val launch = {
                val chosen = destination ?: places.destination
                val (destId, destKind) = chosen?.trackedDestination(to) ?: (to to
                    ir.metromax.model.BrtPlatforms.inferredKind(to))
                vm.startTrip(destId, from, guided, legs, destKind)
                vm.setOrigin(null)
                onOpenLive()
            }
            gate(PermissionNeed.TRIP) { launch() }
        }
    val rideButton: @Composable (String, Boolean, () -> Unit) -> Unit = { label, enabled, launch ->
        if (!autoStart) StartButton(label, enabled, launch)
    }
    if (isMetroOnly(network, origin, destination)) {
        MetroTripStart(vm, ref, route, automatic, canTrack, rideButton, start)
    } else {
        MixedTripStart(vm, ref, route, origin, canTrack, rideButton, start)
    }
}

/** The two ends: each a station, the user's position, or a place picked on the map. */
@Composable
internal fun TripEnds(
    vm: MainViewModel,
    ref: ReferenceData,
    canTrack: Boolean,
    offerLocation: Boolean = true
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val state by vm.tracking.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val network = ref.network
    val gate = rememberPermissionGate()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val originPickerCity by vm.tripOriginPickerCity.collectAsStateWithLifecycle()
    var originMessage by remember { mutableStateOf<String?>(null) }
    val here = stringResource(R.string.place_here)
    val near = stringResource(R.string.place_near)
    val noLocation = stringResource(R.string.place_no_location)

    PlaceField(
        if (canTrack) R.string.trip_origin else R.string.trip_origin_required,
        places.origin,
        network,
        ref.mapPlane,
        stringResource(if (canTrack) R.string.trip_origin_auto else R.string.trip_choose),
        onPick = { place ->
            vm.setOrigin(place)
            originMessage = null
            place?.stationId?.let { id ->
                vm.updateSettings { current ->
                    current.copy(
                        recentOrigins =
                            RecentOrigins.record(
                                current.recentOrigins,
                                ref.city.id,
                                id
                            )
                    )
                }
            }
        },
        recentStations = settings.recentOrigins[ref.city.id].orEmpty(),
        onAutomatic = if (canTrack) ({ vm.setOrigin(null); originMessage = null }) else null,
        onMyLocation = if (offerLocation) ({
            gate(PermissionNeed.LOCATION) {
                scope.launch {
                    val place = myPlace(context, state.gps, ref, here, near)
                    originMessage = if (place == null) noLocation else null
                    if (place != null) vm.setOrigin(place)
                }
            }
        }) else null,
        pins = settings.pinnedOrigins,
        onPinsChange = { list -> vm.updateSettings { it.copy(pinnedOrigins = list) } },
        message = originMessage,
        onOpenRequested = if (originPickerCity == ref.city) ({ vm.originPickerOpened(ref.city) }) else null,
    )
    PlaceField(
        R.string.trip_destination,
        places.destination,
        network,
        ref.mapPlane,
        stringResource(R.string.trip_choose),
        onPick = { vm.setDestination(it) },
        pins = settings.pinnedDestinations,
        onPinsChange = { list -> vm.updateSettings { it.copy(pinnedDestinations = list) } },
    )
}

/** The "my location" button: the tracking's recent fix, else one asked for now. */
private suspend fun myPlace(
    context: Context, tracked: GpsFix?, ref: ReferenceData, here: String, near: String,
): Place? {
    val recent = tracked?.takeIf { RecentFix.isUsable(it, System.currentTimeMillis()) }
    val fix = recent ?: currentFix(context) ?: return null
    return pointPlace(ref.network, LinkResult.Found(fix.lat, fix.lon, here), here, near)
}

/** Metro to metro: the start button (off until there is a destination), the saved trips, then the route. */
@Composable
private fun MetroTripStart(
    vm: MainViewModel,
    ref: ReferenceData,
    route: RouteView,
    position: Place?,
    canTrack: Boolean,
    rideButton: @Composable (String, Boolean, () -> Unit) -> Unit,
    start: (Int, Int?, GuidedWay?, List<TripLeg>) -> Unit,
) {
    val state by vm.tracking.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val advisor by vm.advisor.collectAsStateWithLifecycle()
    val network = ref.network
    val originId = places.origin?.stationId
    val destination = places.destination?.stationId
    val from = originId ?: state.estimate.stationId
    val busDestination = destination?.let(network::isBrtStation) == true
    val boarding = places.origin
    val approach = if (position != null && boarding?.stationId != null) {
        walkToSelectedOrigin(position, boarding)?.let {
            GuidedWay(route.now, position, boarding, PlannedWay(listOf(it)))
        }
    } else null
    if (approach != null) RoutePlanView(approach.way, network, route.nowS)
    val approachMap: @Composable () -> Unit = {
        if (approach != null) WayPanel(
            approach.way,
            network,
            ref.mapPlane,
            approach.from,
            approach.to
        )
    }

    rideButton(
        stringResource(R.string.start_tracking),
        // Tracking is for the metro: a BRT trip shows its estimate only.
        canTrack && destination != null && !busDestination,
    ) {
        destination?.let { start(it, originId, approach, emptyList()) }
        // The origin is for this start only; left in the form it pulled a later trip
        // (restarted mid-ride) back to the old origin (Ahang -> Azadegan, Nov 2026).
    }
    FavouriteTripsPanel(vm, ref)
    if (!canTrack) Banner(stringResource(R.string.trip_pro_only))
    // Without the live detection nobody tells us where the ride starts: the planner asks for it.
    if (!canTrack && destination != null && originId == null) Banner(stringResource(R.string.trip_need_origin))

    if (destination == null || from == null) {
        approachMap()
        return
    }
    val destKind = places.destination?.kind ?: ir.metromax.model.BrtPlatforms.inferredKind(destination)
    val plan = remember(from, destination, destKind, network) {
        network.plan(from, destination, destinationKind = destKind)
    }
    if (plan == null) {
        Banner(stringResource(R.string.trip_no_route), MaterialTheme.colorScheme.errorContainer)
        approachMap()
        return
    }
    // Leaving now: when would we arrive, and how does the route go?
    val journey = remember(plan, route.nowS / 60, advisor) {
        advisor?.journey(
            plan,
            null,
            route.nowS,
            TehranClock.dayType(route.now)
        )
    }
    val times = remember(plan, journey, route.nowS / 15) {
        JourneyTimes.of(
            network,
            plan,
            journey,
            route.nowS
        )
    }
    JourneyHero(times, network, destination, null, null)
    if (route.summary) JourneySummary(times, network) else JourneyTimeline(
        times,
        network,
        currentId = null
    )
    RouteModeButton(route.summary, route.toggle)
    val mapFrom = approach?.from ?: network.stationById[from]?.let(::placeOfStation)
    val mapTo = network.stationById[destination]?.let(::placeOfStation)
    if (mapFrom != null && mapTo != null && times.legs.isNotEmpty()) {
        val mapWay = remember(approach, times) {
            val rides = times.legs.map { leg ->
                Leg.Ride(leg.line.id, leg.stops.map { it.stationId }, 0, leg.arriveS - leg.departS)
            }
            PlannedWay(approach?.way?.legs.orEmpty() + rides)
        }
        WayPanel(mapWay, network, ref.mapPlane, mapFrom, mapTo)
    }
}

/** BRT, a free place, or both: planned over metro, BRT and walking from the nearest stops; the start is above the way. */
@Composable
private fun MixedTripStart(
    vm: MainViewModel,
    ref: ReferenceData,
    route: RouteView,
    origin: Place?,
    canTrack: Boolean,
    rideButton: @Composable (String, Boolean, () -> Unit) -> Unit,
    start: (Int, Int?, GuidedWay?, List<TripLeg>) -> Unit,
) {
    val state by vm.tracking.collectAsStateWithLifecycle()
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val network = ref.network
    val destination = places.destination ?: return
    val originId = places.origin?.stationId
    val from = origin
        ?: state.estimate.stationId?.let { id -> network.stationById[id]?.let(::placeOfStation) }
    if (from == null) {
        Banner(stringResource(R.string.trip_need_origin))
        FavouriteTripsPanel(vm, ref)
        return
    }
    val preview by vm.mixedPreview.result.collectAsStateWithLifecycle()
    val language = AppLocale.current
    LaunchedEffect(ref, from, destination, route.now / MixedPreview.MINUTE_MS, language) {
        vm.mixedPreview.refresh(ref, from, destination, route)
    }
    val current = preview?.takeIf { it.matches(ref, from, destination) } ?: return
    current.alternative?.let { option ->
        Banner(stringResource(R.string.trip_other_platform, option.metres, option.seconds,
            option.way.seconds + option.seconds))
        androidx.compose.material3.TextButton(onClick = { vm.setDestination(option.stop) }) {
            androidx.compose.material3.Text(stringResource(R.string.trip_choose_other_platform))
        }
    }
    val way = choosePreview(current, !places.awaitsAutomaticOriginFor(destination) || !canTrack)
    if (way == null) {
        Banner(stringResource(R.string.trip_no_route), MaterialTheme.colorScheme.errorContainer)
        FavouriteTripsPanel(vm, ref)
        return
    }
    // The metro part is every metro ride that follows without a walk or a bus between, so a change of line does not end it.
    val metroPart = way.metroPart { network.lineById[it]?.mode == TransitMode.METRO }
    // A way on the BRT alone to a stop with a known position is followed by GPS (owner, Dec 2026).
    val busStop = way.rides.lastOrNull()?.stations?.lastOrNull()
        ?.takeIf { network.isBrtStation(it) }?.let(network.stationById::get)
    val busTrip =
        busStop != null && way.rides.all { network.lineById[it.lineId]?.mode == TransitMode.BRT }
    val guided = { GuidedWay(System.currentTimeMillis(), from, destination, way) }
    // Bus and metro on one way (owner, Dec 2026): followed leg by leg, the bus by GPS and the metro by its engine.
    val legs = way.tripLegs { network.lineById[it]?.mode }

    if (legs.isNotEmpty()) {
        if (canTrack) {
            rideButton(stringResource(R.string.start_tracking), true) {
                start(
                    legs.last().toId,
                    from.stationId?.takeIf { it in legs.first().stationIds },
                    guided(),
                    legs,
                )
            }
        }
    } else if (busTrip) {
        if (busStop?.lat == null) Banner(stringResource(R.string.trip_brt_no_tracking))
        else if (canTrack) {
            rideButton(stringResource(R.string.trip_start_brt), true) {
                start(
                    busStop.id,
                    originId?.takeIf { it in way.rides.first().stations },
                    guided(),
                    emptyList()
                )
            }
        }
    } else if (metroPart != null && canTrack) {
        val startName = network.stationById[metroPart.from]?.shown().orEmpty()
        val endName = network.stationById[metroPart.to]?.shown().orEmpty()
        rideButton(stringResource(R.string.trip_start_metro_part_range, startName, endName), true) {
            start(metroPart.to, metroPart.from, guided(), emptyList())
        }
    }
    FavouriteTripsPanel(vm, ref)
    if (!canTrack) Banner(stringResource(R.string.trip_pro_only))
    if (way.rides.isNotEmpty()) OfflineJourney(guided(), network, route)
    RoutePlanView(
        way, network, route.nowS, tracked = when {
        !canTrack -> emptyList()
        legs.isNotEmpty() -> way.rides
        busTrip && busStop?.lat != null -> way.rides.filter { network.lineById[it.lineId]?.mode == TransitMode.BRT }
        else -> metroPart?.rides.orEmpty()
    })
    WayPanel(way, network, ref.mapPlane, from, destination)
}

private const val DEFAULT_STOPS_BEFORE = 1
