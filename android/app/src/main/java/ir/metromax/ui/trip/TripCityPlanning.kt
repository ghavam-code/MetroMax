package ir.metromax.ui.trip

import android.app.Application
import android.os.SystemClock
import ir.metromax.data.reference.ReferenceData
import ir.metromax.engine.Trip
import ir.metromax.model.City
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.OfflineRoute
import ir.metromax.planner.TripCityDecision
import ir.metromax.planner.RouteAlternatives
import ir.metromax.schedule.TehranClock
import ir.metromax.sensors.GpsTracker
import ir.metromax.sensors.TripCityLocation
import ir.metromax.session.TripPlaces
import ir.metromax.session.TripSession
import ir.metromax.tracking.contract.TrackingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ir.metromax.data.settings.AppLocale
import kotlinx.coroutines.flow.Flow

/** Owns city decisions and offline previews for trips, including checks once tracking starts. */
internal class TripCityPlanning(
    private val app: Application,
    private val reference: StateFlow<ReferenceData?>,
    private val session: TripSession,
    private val tracking: StateFlow<TrackingState>,
    private val trip: StateFlow<Trip?>,
    private val cityLocation: TripCityLocation,
    private val setCity: (City) -> Unit,
    private val clearTrip: () -> Unit,
    private val stopTracking: () -> Unit,
    private val language: Flow<String>,
) {
    private val _offlineRoute = MutableStateFlow<OfflineRoute?>(null)
    val offlineRoute: StateFlow<OfflineRoute?> = _offlineRoute
    private var explicitlyKeptTripCity = false

    /** Keeps the selected city when a traveler explicitly starts from an offline preview. */
    fun prepareStart() {
        explicitlyKeptTripCity = session.offlineTripCity.value != null
        if (explicitlyKeptTripCity) clear()
    }

    /** Consumes the automatic request once the matching trip form has opened its picker. */
    fun originPickerOpened(city: City) {
        session.tripOriginPickerCity.compareAndSet(city, null)
    }

    /** Switches maps if needed and requests manual origin selection on the chosen map. */
    fun chooseOutsideTripCity(city: City) {
        if (!session.tripOutsideMaps.value) return
        if (reference.value?.city != city) setCity(city)
        session.tripOutsideMaps.value = false
        session.tripOriginPickerCity.value = city
    }

    /** Keeps planning in the old city or stops the ride and switches to the verified city. */
    fun answerTripCity(decision: TripCityDecision, switch: Boolean) {
        if (session.tripCityDecision.value != decision || reference.value?.city != decision.current) return
        if (switch) {
            setCity(decision.found)
            return
        }
        session.offlineTripCity.value = decision.current
        session.tripCityDecision.value = null
        session.tripPlaces.value = TripPlaces(decision.from, decision.to)
        session.tripOriginPickerCity.value = decision.current.takeIf { decision.from == null }
        clearTrip()
        stopTracking()
    }

    /** City decisions last only until the trip is explicitly cleared or the map changes. */
    fun clear() {
        session.tripCityDecision.value = null
        session.offlineTripCity.value = null
        session.tripOutsideMaps.value = false
        session.tripOriginPickerCity.value = null
        _offlineRoute.value = null
    }

    /** Checks explicitly started trips too, even where the tracking service has no GPS fix of its own. */
    private suspend fun watchTripCity(active: Trip) {
        val ref = reference.value ?: return
        val receiver = GpsTracker.shared(app)
        val gpsClient = GpsTracker.Client()
        val started = SystemClock.elapsedRealtime()
        var verifiedHere = false
        try {
            while (trip.value == active && reference.value === ref && session.tripCityDecision.value == null) {
                val probing =
                    !verifiedHere && SystemClock.elapsedRealtime() - started < CITY_PROBE_MS
                receiver.setWanted(gpsClient, probing, why = "city")
                val cached = if (probing) withContext(Dispatchers.IO) {
                    receiver.lastKnownOrigins()
                } else emptyList()
                val fixes =
                    listOfNotNull(receiver.latest.takeIf { probing }, tracking.value.gps) + cached
                val found = cityLocation.find(fixes, System.currentTimeMillis())?.city
                if (found == ref.city) verifiedHere = true
                if (trip.value != active || reference.value !== ref) return
                val way = session.guidedWay.value?.takeIf { it.way.rides.isNotEmpty() }
                val to = way?.to
                    ?: session.tripPlaces.value.destination?.takeIf { it.stationId == active.destinationId }
                    ?: ref.network.stationById[active.destinationId]?.let(::placeOfStation)
                    ?: return
                val from = way?.from ?: active.originId?.let(ref.network.stationById::get)
                    ?.let(::placeOfStation)
                val decision = if (explicitlyKeptTripCity && !verifiedHere) null
                else TripCityDecision.forTrip(ref.city, found, from, to)
                if (decision != null) {
                    session.tripCityDecision.value = decision
                    return
                }
                delay(CITY_CHECK_INTERVAL_MS)
            }
        } finally {
            receiver.setWanted(gpsClient, false, why = "city")
        }
    }

    /** Watches the active trip and replans the offline preview when its places change. */
    fun observe(scope: CoroutineScope) {
        scope.launch { trip.collectLatest { active -> active?.let { watchTripCity(it) } } }
        scope.launch {
            combine(
                session.offlineTripCity,
                session.tripPlaces,
                reference,
                language,
            ) { city, places, ref, _ -> Triple(city, places, ref) }
                .collectLatest { (city, places, ref) ->
                    _offlineRoute.value = null
                    val from = places.origin ?: return@collectLatest
                    val to = places.destination ?: return@collectLatest
                    if (city == null || ref?.city != city) return@collectLatest
                    val now = System.currentTimeMillis()
                    val way = withContext(Dispatchers.Default) {
                        RouteAlternatives(
                            ref.network, ref.lineTimes, AppLocale.current,
                            AppLocale.unknownStation,
                        ).preferred(
                            from,
                            to,
                            TehranClock.secondOfDay(now)
                        )
                    }?.let { GuidedWay(now, from, to, it) }
                    _offlineRoute.value = OfflineRoute(from, to, way)
                }
        }
    }

    private companion object {
        const val CITY_PROBE_MS = 45_000L
        const val CITY_CHECK_INTERVAL_MS = 3_000L
    }
}
