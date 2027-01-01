package ir.metromax.ui

import ir.metromax.online.ReferenceIssue

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.BuildConfig
import ir.metromax.data.guide.GuideData
import ir.metromax.data.guide.StoryBook
import ir.metromax.data.journal.JournalStats
import ir.metromax.data.journal.MarkKind
import ir.metromax.data.journal.RecordingFiles
import ir.metromax.data.settings.AppSettings
import ir.metromax.engine.Trip
import ir.metromax.engine.TripLeg
import ir.metromax.model.AppLanguage
import ir.metromax.model.City
import ir.metromax.model.LanguageApply
import ir.metromax.model.LanguageSaveGate
import ir.metromax.planner.FavouriteTrip
import ir.metromax.planner.FavouriteTrips
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.LinkResult
import ir.metromax.planner.OfflineRoute
import ir.metromax.planner.Place
import ir.metromax.planner.SavedPlace
import ir.metromax.planner.TripCityDecision
import ir.metromax.profile.ProIcon
import ir.metromax.profile.access
import ir.metromax.schedule.ScheduleAdvisor
import ir.metromax.sensors.TripCityLocation
import ir.metromax.session.TripPlaces
import ir.metromax.tracking.contract.TrackingMode
import ir.metromax.ui.trip.AutomaticTripSearch
import ir.metromax.ui.trip.TripCityPlanning
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import ir.metromax.data.settings.shown
import android.util.Log
import ir.metromax.data.settings.AppLocale
import ir.metromax.planner.PlaceNames
import ir.metromax.ui.trip.MixedPreview
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

/** One-off results the UI reacts to (snackbar, share sheet). */
sealed interface UiEvent {
    data class Exported(val file: File) : UiEvent
    data object NothingToExport : UiEvent
    data object ExportFailed : UiEvent
    data class Deleted(val sessions: Int) : UiEvent
}

/**
 * The ride itself: tracking, trip, timetable, survey marks, settings and data export (live,
 * trip, guide, survey and settings sections). The other sections have their own models.
 */
class MainViewModel(application: Application) : MetroViewModel(application) {
    /** Reopen existing data offline, including a package installed concurrently by the sync worker. */
    suspend fun activateReference(progress: (Float) -> Unit): ReferenceIssue? =
        withContext(Dispatchers.IO) {
            try {
                val issue = container.referenceUpdates.check(initial = true, progress = progress)
                if (issue != null && !container.hasReference()) return@withContext issue
                session.reloadReference()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ReferenceActivation", "Could not open routes: " + e.javaClass.simpleName)
                ReferenceIssue.LOCAL
            }
        }

    /** Claims the daily version reminder away from the UI thread, using Tehran's calendar day. */
    suspend fun claimUpdateReminder(minimum: String?) =
        withContext(Dispatchers.IO) {
            container.baseSettings.claimReminder(
                BuildConfig.VERSION_NAME, minimum,
                LocalDate.now(ZoneId.of("Asia/Tehran")).toString()
            )
        }

    val trip: StateFlow<Trip?> = container.tracking.trip

    val settings: StateFlow<AppSettings> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** Whether the first-start welcome is to be shown; null until the settings are read (nothing is drawn meanwhile). */
    val showIntro: StateFlow<Boolean?> = container.settings.settings.map { !it.introDone }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Whether the fresh-install language page is to be shown. Null until [SettingsRepository.migrate]
     * has finished, so a previous install is not flashed the page.
     */
    val showLanguage: StateFlow<Boolean?> = combine(
        container.settings.settings,
        container.settings.migrated,
    ) { s, ready ->
        if (!ready) null
        else LanguageApply.showFirstRunPage(s.languageConfirmed, s.languageApplyPending, s.introDone)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** True after language migration has finished, so the activity can align its resources. */
    val languageReady: StateFlow<Boolean> =
        container.settings.migrated.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun finishIntro() {
        viewModelScope.launch { container.settings.update { it.copy(introDone = true) } }
    }

    private val languageGate = LanguageSaveGate()
    private val _languageSaving = MutableStateFlow(false)
    val languageSaving: StateFlow<Boolean> = _languageSaving
    private val _languageTarget = MutableStateFlow<AppLanguage?>(null)
    val languageTarget: StateFlow<AppLanguage?> = _languageTarget
    private val _languageError = MutableStateFlow(false)
    val languageError: StateFlow<Boolean> = _languageError

    /**
     * Stores the confirmed language, then [after] if the activity must be recreated.
     * A second tap while a save is running is ignored. The first confirmation of Persian still writes.
     */
    fun setLanguage(language: AppLanguage, firstRun: Boolean = false, after: (Boolean) -> Unit = {}) {
        if (!languageGate.tryBegin()) return
        _languageSaving.value = true
        _languageTarget.value = language
        _languageError.value = false
        viewModelScope.launch {
            var switching = false
            try {
                val now = container.settings.current()
                if (LanguageApply.skipRedundantChoice(
                        language,
                        firstRun,
                        container.settings.applyState(now, language),
                    )
                ) {
                    after(false)
                    return@launch
                }
                val recreate = container.settings.setLanguage(language)
                relocalizeTripNames()
                switching = true
                after(recreate)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AppLanguage", "Could not save language: " + e.javaClass.simpleName)
                _languageError.value = true
            } finally {
                languageGate.end()
                // Keep the cover until the rebuilt activity has drawn the new language.
                // Keep the requested language after an error so retry does not fall back
                // to the language still stored in DataStore.
                if (!switching) {
                    if (!_languageError.value) _languageTarget.value = null
                    _languageSaving.value = false
                }
            }
        }
    }

    /** Clears the language cover once the activity configuration matches the saved language. */
    fun finishLanguageSwitch() {
        _languageTarget.value = null
        _languageSaving.value = false
    }

    /**
     * First-run chips changed after a failed save. Drop the stale retry target so the
     * visible choice is the language the next confirm or retry will apply.
     */
    fun clearLanguageFailure() {
        if (_languageSaving.value) return
        _languageError.value = false
        _languageTarget.value = null
    }

    /** True when DataStore, the mirror and LocaleManager already hold [language]. */
    fun languageFullyApplied(settings: AppSettings, language: AppLanguage): Boolean =
        container.settings.applyComplete(settings, language)

    /**
     * Stored trip ends keep the name from the moment they were chosen. After a language
     * change those labels (and planned walks) are rewritten for the new language.
     */
    private fun relocalizeTripNames() {
        val network = reference.value?.network ?: return
        val language = AppLocale.current
        val missing = AppLocale.unknownStation
        tripSession.tripPlaces.update { places ->
            places.copy(
                origin = places.origin?.let { PlaceNames.relocalize(it, network, language, missing) },
                destination = places.destination?.let {
                    PlaceNames.relocalize(it, network, language, missing)
                },
            )
        }
        tripSession.guidedWay.value = tripSession.guidedWay.value?.let {
            PlaceNames.relocalize(it, network, language, missing)
        }
    }

    /** Timetable calculations for screens that are not tracking (trip preview, tapped station). */
    val advisor: StateFlow<ScheduleAdvisor?> = reference
        .map { ref ->
            ref?.takeIf { !it.timetable.isEmpty }
                ?.let { ScheduleAdvisor(it.network, it.timetable, lineTimes = it.lineTimes) }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val journalStats: StateFlow<JournalStats?> =
        container.journal.stats.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val guide: StateFlow<GuideData?> = session.guide
    val stories: StateFlow<StoryBook?> = session.stories
    fun ensureGuide() = session.ensureGuide()

    /** Read a station directly when the guide catalog has not been opened in this process. */
    suspend fun stationGuide(id: Int) = container.guide.station(id)
    fun ensureStories() = session.ensureStories()

    internal val mixedPreview = MixedPreview(viewModelScope)
    private val tripSession = session.tripSession

    // --- The trip's two places, and a place shared in from another app ---
    val tripPlaces: StateFlow<TripPlaces> = tripSession.tripPlaces
    val sharedPlace: StateFlow<LinkResult.Found?> = tripSession.sharedPlace
    val linkFailed: StateFlow<Boolean> = tripSession.linkFailed

    fun setOrigin(place: Place?) = tripSession.tripPlaces.update { it.copy(origin = place) }
    fun setDestination(place: Place?) =
        tripSession.tripPlaces.update { it.copy(destination = place) }

    /** A link or text another app shared: its place goes to the dialog "origin or destination?". */
    fun offerLink(text: String) {
        viewModelScope.launch {
            val found = session.placeFrom(text)
            if (found != null) tripSession.sharedPlace.value =
                found else tripSession.linkFailed.value = true
        }
    }

    /** The place in [text], for a field that already knows which end it is (no question). */
    fun placeFromText(text: String, onResult: (LinkResult.Found?) -> Unit) {
        viewModelScope.launch { onResult(session.placeFrom(text)) }
    }

    fun clearSharedPlace() {
        tripSession.sharedPlace.value = null
    }

    fun clearLinkFailed() {
        tripSession.linkFailed.value = false
    }

    /** Invite code from a link the app was opened with (the profile section fills it in). */
    val pendingInvite = session.pendingInvite

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val appVersion: String = BuildConfig.VERSION_NAME

    /** Station tracking and data collection are two independent switches. */
    fun startTracking() {
        // Searching without a planned way: an earlier ride's walk must not come back on the map.
        tripSession.guidedWay.value = null
        container.tracking.start(TrackingMode.TRIP)
    }

    val guidedWay: StateFlow<GuidedWay?> = tripSession.guidedWay

    internal val tripCityDecision: StateFlow<TripCityDecision?> = tripSession.tripCityDecision
    internal val offlineTripCity: StateFlow<City?> = tripSession.offlineTripCity
    private val cityLocation = TripCityLocation(application)
    private val tripCity = TripCityPlanning(
        application, reference, tripSession, tracking, trip, cityLocation, ::setCity,
        clearTrip = { container.tracking.setTrip(null) }, stopTracking = ::stopTracking,
        language = container.settings.settings.map { it.language }.distinctUntilChanged(),
    )
    private val routeSearch = AutomaticTripSearch(
        application, viewModelScope, reference, tripSession, tracking, trip, cityLocation,
        ::startTracking, ::stopTracking,
        { dest, origin, guided, legs, kind -> startTrip(dest, origin, guided, legs, kind) },
    )
    internal val offlineRoute: StateFlow<OfflineRoute?> = tripCity.offlineRoute
    val routeSearchStarted: StateFlow<Long?> = routeSearch.started
    val routeSearchExpired: StateFlow<Boolean> = routeSearch.expired
    internal val tripOutsideMaps = tripSession.tripOutsideMaps
    internal val tripOriginPickerCity = tripSession.tripOriginPickerCity

    /** Consumes the automatic request once the matching trip form has opened its picker. */
    internal fun originPickerOpened(city: City) = tripCity.originPickerOpened(city)

    /** Switches maps if needed and requests manual origin selection on the chosen map. */
    internal fun chooseOutsideTripCity(city: City) = tripCity.chooseOutsideTripCity(city)

    /** Resolves the selected destination independently of the visible tab. */
    fun searchAutomaticTrip(destination: Place) = routeSearch.start(destination)

    /** Cancels the active automatic origin search. */
    fun cancelRouteSearch() {
        routeSearch.cancel()
    }

    // --- Saved trips ---
    val favourites: StateFlow<List<FavouriteTrip>> =
        container.favourites.trips.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addFavourite(name: String, origin: Place?, destination: Place) {
        val trip = FavouriteTrip(
            System.currentTimeMillis(),
            settings.value.city,
            name,
            origin?.let(SavedPlace::of),
            SavedPlace.of(destination)
        )
        viewModelScope.launch { container.favourites.update { FavouriteTrips.add(it, trip) } }
    }

    fun removeFavourite(id: Long) {
        viewModelScope.launch { container.favourites.update { FavouriteTrips.remove(it, id) } }
    }

    /** A saved trip chosen: both its ends go into the form. */
    fun useFavourite(trip: FavouriteTrip) {
        tripSession.tripPlaces.value =
            TripPlaces(trip.origin?.toPlace(), trip.destination.toPlace())
    }

    fun startSurvey() = container.tracking.start(TrackingMode.SURVEY)

    /** Ends data collection only; a tracking that is on goes on. */
    fun stopSurvey() = container.tracking.stop(TrackingMode.SURVEY)

    /** Ends station tracking only; a data collection that is on goes on. */
    fun stopTracking() {
        cancelRouteSearch()
        tripSession.guidedWay.value = null
        container.tracking.stop(TrackingMode.TRIP)
    }

    /** The line data is collected on (a bus line makes the satellite receiver follow it). */
    fun surveyLine(lineId: String?) = container.tracking.surveyLine(lineId)
    fun stopAlarm() = container.tracking.stopAlarm()

    val currentRoom = container.chatHub.detected

    /** Unread messages in the room selected by the passenger. */
    val chatUnread: StateFlow<Int> = container.chatHub.unread

    /** Unread messages of the notification section (badge in the menu). */
    val inboxUnread: StateFlow<Int> = container.inbox.unread
    fun answerMissed(reroute: Boolean) = container.tracking.answerMissed(reroute)

    /** Starts tracking the route, retaining the chosen places when it came from offline planning. */
    fun startTrip(
        destinationId: Int,
        originId: Int?,
        guided: GuidedWay? = null,
        legs: List<TripLeg> = emptyList(),
        destinationKind: ir.metromax.model.PlaceKind = ir.metromax.model.BrtPlatforms.inferredKind(destinationId),
    ) {
        if (tripCityDecision.value != null) return
        tripCity.prepareStart()
        tripSession.guidedWay.value = guided
        // setTrip also starts the tracking service when it is not running yet. The origin
        // only steers the estimate; it is not recorded as survey data (often picked at home).
        container.tracking.setTrip(
            Trip(
                destinationId,
                settings.value.alarmStopsBefore,
                originId,
                legs,
                destinationKind,
            )
        )
    }

    /**
     * Another city's metro (Settings): whatever runs on the old city's stations ends (trip, tracking, data
     * collection, chosen places), then every section gets the new city's data.
     */
    fun setCity(city: City) {
        if (settings.value.city == city.id) return
        cancelRouteSearch()
        tripCity.clear()
        tripSession.tripPlaces.value = TripPlaces()
        tripSession.guidedWay.value = null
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
        tripSession.tripPlaces.value = TripPlaces()
        tripCity.clear()
        container.tracking.setTrip(null)
        stopTracking()
    }

    /** Keeps planning in the old city or stops the ride and switches to the verified city. */
    internal fun answerTripCity(decision: TripCityDecision, switch: Boolean) =
        tripCity.answerTripCity(decision, switch)

    init {
        tripCity.observe(viewModelScope)
        // The metro part of a mixed way ended by arriving (not cancelled): the way goes on from that station, so the
        // plan on the trip screen shows what is left (where to go and which stations) instead of the whole way again.
        viewModelScope.launch {
            var previous: Trip? = null
            trip.collect { now ->
                val ended = previous
                previous = now
                if (ended == null || now != null || offlineTripCity.value != null || tripCityDecision.value != null) return@collect
                val destination = tripSession.tripPlaces.value.destination ?: return@collect
                if (destination.stationId == ended.destinationId) return@collect
                val station = reference.value?.network?.stationById?.get(ended.destinationId)
                    ?: return@collect
                tripSession.tripPlaces.update {
                    it.copy(
                        origin = Place(
                            station.shown(),
                            station.lat ?: 0.0,
                            station.lon ?: 0.0,
                            station.id
                        )
                    )
                }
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
        runCatching { ProIcon.apply(getApplication(), profile.value.access().pro) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun export() {
        if (!BuildConfig.ADMIN_EDITION) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // The app's own storage: other apps cannot browse it; shared only through FileProvider.
                val dir = RecordingFiles(getApplication()).dir
                val file = container.journal.export(
                    dir = dir,
                    deviceId = container.settings.deviceId(),
                    appVersion = appVersion,
                    referenceDataVersion = reference.value?.dataVersion,
                    activeSessionId = tracking.value.sessionId,
                    stationName = { id -> reference.value?.network?.stationById?.get(id)?.shown() },
                    lineName = { id -> reference.value?.network?.lineById?.get(id)?.shown() },
                    outingOpen = tracking.value.running,
                )
                // Nothing new to write (the outing is still running, or the automatic export already did): share the latest recording instead.
                val toShare = file ?: RecordingFiles(getApplication()).list().firstOrNull()?.file
                _events.send(if (toShare != null) UiEvent.Exported(toShare) else UiEvent.NothingToExport)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("Recordings", "Export failed: ${error.javaClass.simpleName}")
                _events.send(UiEvent.ExportFailed)
            }
        }
    }

    fun deleteExported() {
        viewModelScope.launch {
            container.history.ready()
            _events.send(UiEvent.Deleted(container.journal.deleteExported()))
        }
    }
}
