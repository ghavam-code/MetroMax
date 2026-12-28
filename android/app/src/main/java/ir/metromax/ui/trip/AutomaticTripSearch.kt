package ir.metromax.ui.trip

import android.app.Application
import android.os.SystemClock
import ir.metromax.R
import ir.metromax.engine.detection.GpsQuality
import ir.metromax.data.reference.ReferenceData
import ir.metromax.engine.Trip
import ir.metromax.engine.TripLeg
import ir.metromax.model.RecentFix
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.Place
import ir.metromax.planner.TripCityDecision
import ir.metromax.planner.RouteAlternatives
import ir.metromax.schedule.TehranClock
import ir.metromax.sensors.GpsTracker
import ir.metromax.sensors.TripCityLocation
import ir.metromax.session.TripSession
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Owns automatic route search and its temporary GPS receiver across tab changes. */
internal class AutomaticTripSearch(
    private val app: Application,
    private val scope: CoroutineScope,
    private val reference: StateFlow<ReferenceData?>,
    private val session: TripSession,
    private val tracking: StateFlow<TrackingState>,
    private val trip: StateFlow<Trip?>,
    private val cityLocation: TripCityLocation,
    private val startTracking: () -> Unit,
    private val stopTracking: () -> Unit,
    private val startTrip: (Int, Int?, GuidedWay, List<TripLeg>, ir.metromax.model.PlaceKind) -> Unit,
) {
    private val _routeSearchStarted = MutableStateFlow<Long?>(null)
    val started: StateFlow<Long?> = _routeSearchStarted
    private val _routeSearchExpired = MutableStateFlow(false)
    val expired: StateFlow<Boolean> = _routeSearchExpired

    private var searchJob: Job? = null

    /** Resolves the selected destination independently of the visible tab. */
    fun start(destination: Place) {
        if (searchJob?.isActive == true || session.tripCityDecision.value != null || session.offlineTripCity.value != null || session.tripOutsideMaps.value) return
        val ref = reference.value ?: return
        val start = SystemClock.elapsedRealtime()
        val hadTracking = tracking.value.trackingOn
        val receiver = GpsTracker.shared(app)
        val gpsClient = GpsTracker.Client()
        _routeSearchExpired.value = false
        _routeSearchStarted.value = start
        if (!hadTracking) startTracking()
        searchJob = scope.launch {
            var launched = false
            try {
                val resolved = withTimeoutOrNull(ROUTE_SEARCH_TIMEOUT_MS) {
                    var tried: Place? = null
                    while (session.tripPlaces.value.awaitsAutomaticOriginFor(destination) &&
                        reference.value?.city == ref.city && Permissions.isLocationEnabled(app) &&
                        !Permissions.isAirplaneMode(app)
                    ) {
                        receiver.setWanted(gpsClient, true, why = "search")
                        val now = System.currentTimeMillis()
                        val fixes = listOfNotNull(receiver.latest, tracking.value.gps) +
                                withContext(Dispatchers.IO) { receiver.lastKnownOrigins() }
                        val location = cityLocation.find(fixes.filter { GpsQuality.of(it, now) >= GpsQuality.POOR }, now)
                        val decision =
                            TripCityDecision.forTrip(ref.city, location?.city, null, destination)
                        if (!isCurrent(ref, destination)) break
                        if (location?.outside == true) {
                            session.tripOutsideMaps.value = true
                            break
                        }
                        if (decision != null) {
                            session.tripCityDecision.value = decision
                            break
                        }
                        val fix = fixes
                            .filter { RecentFix.usableOrigin(it, ref.city.map, now) }
                            .filter { GpsQuality.of(it, now) >= GpsQuality.POOR }
                            .maxWithOrNull(compareBy<ir.metromax.model.GpsFix> { GpsQuality.of(it, now) }
                                .thenBy { -it.accuracyM }.thenBy { it.timeMillis })
                        val estimate = tracking.value.estimate
                        val point = fix?.let {
                            Place(
                                ir.metromax.data.settings.AppLocale.localized(app)
                                    .getString(R.string.place_here),
                                it.lat,
                                it.lon
                            )
                        }
                        val signal = tracking.value.detection
                        val station = signal?.takeIf { it.confirmed }?.station
                            ?: estimate.stationId?.takeIf { estimate.knownServing > 0 }
                        val origin = point?.takeIf { GpsQuality.of(fix, now) >= GpsQuality.GOOD }
                            ?: station?.let(ref.network.stationById::get)?.let(::placeOfStation) ?: point
                        if (origin != null && tried != origin) {
                            tried = origin
                            val way = withContext(Dispatchers.Default) {
                                RouteAlternatives(
                                    ref.network, ref.lineTimes, ir.metromax.data.settings.AppLocale.current,
                                    ir.metromax.data.settings.AppLocale.unknownStation,
                                )
                                    .preferred(origin, destination, TehranClock.secondOfDay(now))
                            }
                            val journey = way?.let {
                                AutomaticJourney.from(
                                    it,
                                    ref.network,
                                    origin.stationId,
                                    destination,
                                )
                            }
                            if (!isCurrent(ref, destination)) break
                            if (journey != null) {
                                val (destId, destKind) = destination.trackedDestination(journey.destination)
                                startTrip(
                                    destId,
                                    journey.origin,
                                    GuidedWay(now, origin, destination, way),
                                    journey.legs,
                                    destKind,
                                )
                                launched = true
                                break
                            }
                        }
                        delay(if (SystemClock.elapsedRealtime() - start >= INITIAL_SEARCH_MS) WEAK_SIGNAL_MS else SEARCH_INTERVAL_MS)
                    }
                    true
                }
                _routeSearchExpired.value = resolved == null
            } finally {
                receiver.setWanted(gpsClient, false, why = "search")
                _routeSearchStarted.value = null
                if (!launched && !hadTracking && trip.value == null) stopTracking()
            }
        }
    }

    /** Rechecks after suspension so a result cannot overwrite a newer trip or map selection. */
    private fun isCurrent(ref: ReferenceData, destination: Place): Boolean =
        reference.value === ref && session.tripPlaces.value.awaitsAutomaticOriginFor(destination) &&
                session.offlineTripCity.value == null && session.tripCityDecision.value == null && !session.tripOutsideMaps.value

    /** Cancels the active automatic origin search. */
    fun cancel() {
        searchJob?.cancel()
    }

    private companion object {
        const val WEAK_SIGNAL_MS = 4_000L
        const val SEARCH_INTERVAL_MS = 1_000L
    }
}
