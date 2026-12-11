package ir.metromax.ui

import ir.metromax.engine.TripLeg
import ir.metromax.planner.SavedPlace
import ir.metromax.planner.FavouriteTrips
import ir.metromax.planner.FavouriteTrip
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.TripCityDecision
import ir.metromax.planner.TripPlanner
import ir.metromax.planner.OfflineRoute
import ir.metromax.schedule.TehranClock
import ir.metromax.sensors.GpsTracker
import ir.metromax.sensors.TripCityLocation
import ir.metromax.ui.trip.placeOfStation
import ir.metromax.tracking.contract.TrackingMode
import kotlinx.coroutines.flow.update
import ir.metromax.planner.LinkResult
import ir.metromax.planner.Place
import ir.metromax.session.TripPlaces
import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.BuildConfig
import ir.metromax.data.guide.GuideData
import ir.metromax.data.guide.StoryBook
import ir.metromax.data.journal.JournalStats
import ir.metromax.data.journal.RecordingFiles
import ir.metromax.data.journal.MarkKind
import ir.metromax.data.settings.AppSettings
import ir.metromax.engine.Trip
import ir.metromax.model.City
import ir.metromax.profile.ProIcon
import ir.metromax.schedule.ScheduleAdvisor
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/** One-off results the UI reacts to (snackbar, share sheet). */
sealed interface UiEvent {
    data class Exported(val file: File) : UiEvent
    data object NothingToExport : UiEvent
    data class Deleted(val sessions: Int) : UiEvent
}

/**
 * The ride itself: tracking, trip, timetable, survey marks, settings and data export (live,
 * trip, guide, survey and settings sections). The other sections have their own models.
 */
class MainViewModel(application: Application) : MetroViewModel(application) {
    /** A verified account downloads once. Existing installations can retry opening their reference offline. */
    suspend fun activateReference(): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            if (!container.hasReference() && !container.referenceUpdates.check() && !container.hasReference()) return@withContext false
            session.reloadReference()
            true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { android.util.Log.w("ReferenceActivation", "Could not activate reference", e); false }
    }
    /** Claims the daily version reminder away from the UI thread, using Tehran's calendar day. */
    suspend fun claimUpdateReminder(minimum: String?) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        container.baseSettings.claimReminder(BuildConfig.VERSION_NAME, minimum,
            java.time.LocalDate.now(java.time.ZoneId.of("Asia/Tehran")).toString())
    }

    val trip: StateFlow<Trip?> = container.tracking.trip

    val settings: StateFlow<AppSettings> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** Whether the first-start welcome is to be shown; null until the settings are read (nothing is drawn meanwhile). */
    val showIntro: StateFlow<Boolean?> = container.settings.settings.map { !it.introDone }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun finishIntro() {
        viewModelScope.launch { container.settings.update { it.copy(introDone = true) } }
    }

    /** Timetable calculations for screens that are not tracking (trip preview, tapped station). */
    val advisor: StateFlow<ScheduleAdvisor?> = reference
        .map { ref -> ref?.takeIf { !it.timetable.isEmpty }?.let { ScheduleAdvisor(it.network, it.timetable, lineTimes = it.lineTimes) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val journalStats: StateFlow<JournalStats?> =
        container.journal.stats.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val guide: StateFlow<GuideData?> = session.guide
    val stories: StateFlow<StoryBook?> = session.stories

    // --- The trip's two places, and a place shared in from another app ---
    val tripPlaces: StateFlow<TripPlaces> = session.tripPlaces
    val sharedPlace: StateFlow<LinkResult.Found?> = session.sharedPlace
    val linkFailed: StateFlow<Boolean> = session.linkFailed

    fun setOrigin(place: Place?) = session.tripPlaces.update { it.copy(origin = place) }
    fun setDestination(place: Place?) = session.tripPlaces.update { it.copy(destination = place) }

    /** A link or text another app shared: its place goes to the dialog "origin or destination?". */
    fun offerLink(text: String) {
        viewModelScope.launch {
            val found = session.placeFrom(text)
            if (found != null) session.sharedPlace.value = found else session.linkFailed.value = true
        }
    }

    /** The place in [text], for a field that already knows which end it is (no question). */
    fun placeFromText(text: String, onResult: (LinkResult.Found?) -> Unit) {
        viewModelScope.launch { onResult(session.placeFrom(text)) }
    }

    fun clearSharedPlace() { session.sharedPlace.value = null }
    fun clearLinkFailed() { session.linkFailed.value = false }

    /** Invite code from a link the app was opened with (the profile section fills it in). */
    val pendingInvite = session.pendingInvite

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val appVersion: String = BuildConfig.VERSION_NAME

    /** Station tracking and data collection are two independent switches. */
    fun startTracking() {
        // Searching without a planned way: an earlier ride's walk must not come back on the map.
        session.guidedWay.value = null
        container.tracking.start(TrackingMode.TRIP)
    }

    val guidedWay: StateFlow<GuidedWay?> = session.guidedWay

    internal val tripCityDecision: StateFlow<TripCityDecision?> = session.tripCityDecision
    internal val offlineTripCity: StateFlow<City?> = session.offlineTripCity
    private val cityLocation = TripCityLocation(application)
    private val _offlineRoute = kotlinx.coroutines.flow.MutableStateFlow<OfflineRoute?>(null)
    internal val offlineRoute: StateFlow<OfflineRoute?> = _offlineRoute

    private val _routeSearchStarted = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)
    val routeSearchStarted: StateFlow<Long?> = _routeSearchStarted
    private val _routeSearchExpired = kotlinx.coroutines.flow.MutableStateFlow(false)
    val routeSearchExpired: StateFlow<Boolean> = _routeSearchExpired
    internal val tripOutsideMaps = session.tripOutsideMaps
    internal val tripOriginPickerCity = session.tripOriginPickerCity

    /** Consumes the automatic request once the matching trip form has opened its picker. */
    internal fun originPickerOpened(city: City) {
        session.tripOriginPickerCity.compareAndSet(city, null)
    }

    /** Switches maps if needed and requests manual origin selection on the chosen map. */
    internal fun chooseOutsideTripCity(city: City) {
        if (!tripOutsideMaps.value) return
        if (reference.value?.city != city) setCity(city)
        session.tripOutsideMaps.value = false
        session.tripOriginPickerCity.value = city
    }

    private var routeSearch: kotlinx.coroutines.Job? = null

    /** Resolves the selected destination independently of the visible tab. */
    fun searchAutomaticTrip(destination: Place) {
        if (routeSearch?.isActive == true || tripCityDecision.value != null || offlineTripCity.value != null || tripOutsideMaps.value) return
        val ref = reference.value ?: return
        val app = getApplication<Application>()
        val start = android.os.SystemClock.elapsedRealtime()
        val hadTracking = tracking.value.trackingOn
        val receiver = ir.metromax.sensors.GpsTracker(app)
        _routeSearchExpired.value = false
        _routeSearchStarted.value = start
        if (!hadTracking) startTracking()
        routeSearch = viewModelScope.launch {
            var launched = false
            try {
                val resolved = kotlinx.coroutines.withTimeoutOrNull(ir.metromax.ui.trip.ROUTE_SEARCH_TIMEOUT_MS) {
                    var tried: Place? = null
                    while (tripPlaces.value.destination == destination && tripPlaces.value.origin == null &&
                        reference.value?.city == ref.city && ir.metromax.util.Permissions.isLocationEnabled(app) &&
                        !ir.metromax.util.Permissions.isAirplaneMode(app)) {
                        receiver.setWanted(true)
                        val now = System.currentTimeMillis()
                        val fixes = listOfNotNull(receiver.latest, tracking.value.gps) +
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { receiver.lastKnownOrigins() }
                        val location = cityLocation.find(fixes, now)
                        val decision = TripCityDecision.forTrip(ref.city, location?.city, null, destination)
                        if (location?.outside == true && reference.value === ref &&
                            tripPlaces.value.destination == destination && tripPlaces.value.origin == null) {
                            session.tripOutsideMaps.value = true
                            break
                        }
                        if (decision != null && reference.value === ref && tripPlaces.value.destination == destination &&
                            tripPlaces.value.origin == null) {
                            session.tripCityDecision.value = decision
                            break
                        }
                        val fix = fixes
                            .filter { ir.metromax.model.RecentFix.usableOrigin(it, ref.city.map, now) }
                            .minByOrNull { it.accuracyM }
                        val estimate = tracking.value.estimate
                        val origin = fix?.let { Place(app.getString(ir.metromax.R.string.place_here), it.lat, it.lon) }
                            ?: estimate.stationId?.takeIf { estimate.knownServing > 0 }
                                ?.let(ref.network.stationById::get)?.let { ir.metromax.ui.trip.placeOfStation(it) }
                        if (origin != null && tried != origin) {
                            tried = origin
                            val way = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                ir.metromax.planner.TripPlanner(ref.network, ref.lineTimes)
                                    .plan(origin, destination, ir.metromax.schedule.TehranClock.secondOfDay(now))
                            }
                            val journey = way?.let { ir.metromax.ui.trip.AutomaticJourney.from(it, ref.network, origin.stationId) }
                            if (journey != null && reference.value === ref && offlineTripCity.value == null &&
                                tripPlaces.value.destination == destination && tripPlaces.value.origin == null) {
                                startTrip(journey.destination, journey.origin, GuidedWay(now, origin, destination, way), journey.legs)
                                launched = true
                                break
                            }
                        }
                        kotlinx.coroutines.delay(1_000)
                    }
                    true
                }
                _routeSearchExpired.value = resolved == null
            } finally {
                receiver.release()
                _routeSearchStarted.value = null
                if (!launched && !hadTracking && trip.value == null) stopTracking()
            }
        }
    }

    /** Cancels the active automatic origin search. */
    fun cancelRouteSearch() { routeSearch?.cancel() }

    // --- Saved trips ---
    val favourites: StateFlow<List<FavouriteTrip>> =
        container.favourites.trips.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addFavourite(name: String, origin: Place?, destination: Place) {
        val trip = FavouriteTrip(System.currentTimeMillis(), settings.value.city, name, origin?.let(SavedPlace::of), SavedPlace.of(destination))
        viewModelScope.launch { container.favourites.update { FavouriteTrips.add(it, trip) } }
    }

    fun removeFavourite(id: Long) {
        viewModelScope.launch { container.favourites.update { FavouriteTrips.remove(it, id) } }
    }

    /** A saved trip chosen: both its ends go into the form. */
    fun useFavourite(trip: FavouriteTrip) {
        session.tripPlaces.value = TripPlaces(trip.origin?.toPlace(), trip.destination.toPlace())
    }

    fun startSurvey() = container.tracking.start(TrackingMode.SURVEY)

    /** Ends data collection only; a tracking that is on goes on. */
    fun stopSurvey() = container.tracking.stop(TrackingMode.SURVEY)

    /** Ends station tracking only; a data collection that is on goes on. */
    fun stopTracking() {
        cancelRouteSearch()
        session.guidedWay.value = null
        container.tracking.stop(TrackingMode.TRIP)
    }

    /** The line data is collected on (a bus line makes the satellite receiver follow it). */
    fun surveyLine(lineId: String?) = container.tracking.surveyLine(lineId)
    fun stopAlarm() = container.tracking.stopAlarm()
    /** Unread chat messages of the room the user was put in by the ride (red badge in the menu). */
    val chatUnread: StateFlow<Int> = container.chatHub.unread
    /** Unread messages of the notification section (badge in the menu). */
    val inboxUnread: StateFlow<Int> = container.inbox.unread
    fun answerMissed(reroute: Boolean) = container.tracking.answerMissed(reroute)

    private var explicitlyKeptTripCity = false

    /** Starts tracking the route, retaining the chosen places when it came from offline planning. */
    fun startTrip(destinationId: Int, originId: Int?, guided: GuidedWay? = null, legs: List<TripLeg> = emptyList()) {
        if (tripCityDecision.value != null) return
        explicitlyKeptTripCity = offlineTripCity.value != null
        if (explicitlyKeptTripCity) clearCityDecision()
        session.guidedWay.value = guided
        // setTrip also starts the tracking service when it is not running yet. The origin
        // only steers the estimate; it is not recorded as survey data (often picked at home).
        container.tracking.setTrip(Trip(destinationId, settings.value.alarmStopsBefore, originId, legs))
    }

    /**
     * Another city's metro (Settings): whatever runs on the old city's stations ends (trip, tracking, data
     * collection, chosen places), then every section gets the new city's data.
     */
    fun setCity(city: City) {
        if (settings.value.city == city.id) return
        cancelRouteSearch()
        clearCityDecision()
        session.tripPlaces.value = TripPlaces()
        session.guidedWay.value = null
        container.tracking.setTrip(null)
        container.tracking.stop()
        viewModelScope.launch {
            container.settings.setCity(city)
            session.reloadReference()
        }
    }

    /** One cancel for the trip and the live search: the trip, its alarm, the tracking and the chosen places all end. */
    fun cancelTrip() {
        // The places go first: the trip watcher below must see a cancel, not an arrival.
        session.tripPlaces.value = TripPlaces()
        clearCityDecision()
        container.tracking.setTrip(null)
        stopTracking()
    }

    /** Keeps planning in the old city or stops the ride and switches to the verified city. */
    internal fun answerTripCity(decision: TripCityDecision, switch: Boolean) {
        if (tripCityDecision.value != decision || reference.value?.city != decision.current) return
        if (switch) {
            setCity(decision.found)
            return
        }
        session.offlineTripCity.value = decision.current
        session.tripCityDecision.value = null
        session.tripPlaces.value = TripPlaces(decision.from, decision.to)
        session.tripOriginPickerCity.value = decision.current.takeIf { decision.from == null }
        container.tracking.setTrip(null)
        stopTracking()
    }

    /** City decisions last only until the trip is explicitly cleared or the map changes. */
    private fun clearCityDecision() {
        session.tripCityDecision.value = null
        session.offlineTripCity.value = null
        session.tripOutsideMaps.value = false
        session.tripOriginPickerCity.value = null
        _offlineRoute.value = null
    }

    /** Checks explicitly started trips too, even where the tracking service has no GPS fix of its own. */
    private suspend fun watchTripCity(active: Trip) {
        val ref = reference.value ?: return
        val receiver = GpsTracker(getApplication())
        val started = android.os.SystemClock.elapsedRealtime()
        var verifiedHere = false
        try {
            while (trip.value == active && reference.value === ref && tripCityDecision.value == null) {
                val probing = !verifiedHere && android.os.SystemClock.elapsedRealtime() - started < CITY_PROBE_MS
                receiver.setWanted(probing)
                val cached = if (probing) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    receiver.lastKnownOrigins()
                } else emptyList()
                val fixes = listOfNotNull(receiver.latest.takeIf { probing }, tracking.value.gps) + cached
                val found = cityLocation.find(fixes, System.currentTimeMillis())?.city
                if (found == ref.city) verifiedHere = true
                if (trip.value != active || reference.value !== ref) return
                val way = guidedWay.value?.takeIf { it.way.rides.isNotEmpty() }
                val to = way?.to ?: tripPlaces.value.destination?.takeIf { it.stationId == active.destinationId }
                    ?: ref.network.stationById[active.destinationId]?.let(::placeOfStation) ?: return
                val from = way?.from ?: active.originId?.let(ref.network.stationById::get)?.let(::placeOfStation)
                val decision = if (explicitlyKeptTripCity && !verifiedHere) null
                    else TripCityDecision.forTrip(ref.city, found, from, to)
                if (decision != null) {
                    session.tripCityDecision.value = decision
                    return
                }
                kotlinx.coroutines.delay(CITY_CHECK_INTERVAL_MS)
            }
        } finally {
            receiver.release()
        }
    }

    init {
        viewModelScope.launch { trip.collectLatest { active -> active?.let { watchTripCity(it) } } }
        viewModelScope.launch {
            combine(offlineTripCity, tripPlaces, reference) { city, places, ref -> Triple(city, places, ref) }
                .collectLatest { (city, places, ref) ->
                    _offlineRoute.value = null
                    val from = places.origin ?: return@collectLatest
                    val to = places.destination ?: return@collectLatest
                    if (city == null || ref?.city != city) return@collectLatest
                    val now = System.currentTimeMillis()
                    val way = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        TripPlanner(ref.network, ref.lineTimes).plan(from, to, TehranClock.secondOfDay(now))
                    }?.let { GuidedWay(now, from, to, it) }
                    _offlineRoute.value = OfflineRoute(from, to, way)
                }
        }
        // The metro part of a mixed way ended by arriving (not cancelled): the way goes on from that station, so the
        // plan on the trip screen shows what is left (where to go and which stations) instead of the whole way again.
        viewModelScope.launch {
            var previous: Trip? = null
            trip.collect { now ->
                val ended = previous
                previous = now
                if (ended == null || now != null || offlineTripCity.value != null || tripCityDecision.value != null) return@collect
                val destination = session.tripPlaces.value.destination ?: return@collect
                if (destination.stationId == ended.destinationId) return@collect
                val station = reference.value?.network?.stationById?.get(ended.destinationId) ?: return@collect
                session.tripPlaces.update { it.copy(origin = Place(station.nameFa, station.lat ?: 0.0, station.lon ?: 0.0, station.id)) }
            }
        }
    }

    fun mark(stationId: Int, kind: String = MarkKind.ARRIVED, lineId: String? = null) =
        container.tracking.mark(stationId, kind, lineId)

    fun feedback(stationId: Int, correct: Boolean, correctedStationId: Int? = null) =
        container.tracking.feedback(stationId, correct, correctedStationId)

    fun note(text: String) = container.tracking.note(text)
    fun noteWaitSeconds(): Int = container.tracking.noteWaitSeconds()

    /**
     * The home-screen icon follows the subscription. Switched only when the app leaves the
     * screen: some launchers close the app when its launcher entry changes (Honor, Nov 2026).
     */
    fun applyLauncherIcon() {
        runCatching { ProIcon.apply(getApplication(), profile.value.isPro()) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun export() {
        viewModelScope.launch {
            // The app's own storage: other apps cannot browse it; shared only through FileProvider.
            val dir = RecordingFiles(getApplication()).dir
            val file = container.journal.export(
                dir = dir,
                deviceId = container.settings.deviceId(),
                appVersion = appVersion,
                referenceDataVersion = reference.value?.dataVersion,
                activeSessionId = tracking.value.sessionId,
                stationName = { id -> reference.value?.network?.stationById?.get(id)?.nameFa },
                lineName = { id -> reference.value?.network?.lineById?.get(id)?.nameFa },
            )
            // Nothing new to write (the automatic export after a stop already did): share the latest recording instead.
            val toShare = file ?: RecordingFiles(getApplication()).list().firstOrNull()?.file
            _events.send(if (toShare != null) UiEvent.Exported(toShare) else UiEvent.NothingToExport)
        }
    }

    fun deleteExported() {
        viewModelScope.launch {
            container.history.ready()
            _events.send(UiEvent.Deleted(container.journal.deleteExported()))
        }
    }

    private companion object {
        const val CITY_PROBE_MS = 45_000L
        const val CITY_CHECK_INTERVAL_MS = 3_000L
    }
}
