package ir.metroyab.ui

import ir.metroyab.tracking.contract.TrackingMode
import kotlinx.coroutines.flow.update
import ir.metroyab.planner.LinkResult
import ir.metroyab.planner.Place
import ir.metroyab.session.TripPlaces
import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metroyab.BuildConfig
import ir.metroyab.data.guide.GuideData
import ir.metroyab.data.journal.JournalStats
import ir.metroyab.data.journal.MarkKind
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.engine.Trip
import ir.metroyab.profile.ProIcon
import ir.metroyab.schedule.ScheduleAdvisor
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    val trip: StateFlow<Trip?> = container.tracking.trip

    val settings: StateFlow<AppSettings> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** Timetable calculations for screens that are not tracking (trip preview, tapped station). */
    val advisor: StateFlow<ScheduleAdvisor?> = reference
        .map { ref -> ref?.takeIf { !it.timetable.isEmpty }?.let { ScheduleAdvisor(it.network, it.timetable, lineTimes = it.lineTimes) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val journalStats: StateFlow<JournalStats?> =
        container.journal.stats.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val guide: StateFlow<GuideData?> = session.guide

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
    fun startTracking() = container.tracking.start(TrackingMode.TRIP)

    fun startSurvey() = container.tracking.start(TrackingMode.SURVEY)

    /** Ends data collection only; a tracking that is on goes on. */
    fun stopSurvey() = container.tracking.stop(TrackingMode.SURVEY)

    /** Ends station tracking only; a data collection that is on goes on. */
    fun stopTracking() = container.tracking.stop(TrackingMode.TRIP)

    /** The line data is collected on (a bus line makes the satellite receiver follow it). */
    fun surveyLine(lineId: String?) = container.tracking.surveyLine(lineId)
    fun stopAlarm() = container.tracking.stopAlarm()
    /** Unread chat messages of the room the user was put in by the ride (red badge in the menu). */
    val chatUnread: StateFlow<Int> = container.chatHub.unread
    /** Unread messages of the notification section (badge in the menu). */
    val inboxUnread: StateFlow<Int> = container.inbox.unread
    fun answerMissed(reroute: Boolean) = container.tracking.answerMissed(reroute)

    fun startTrip(destinationId: Int, originId: Int?) {
        // setTrip also starts the tracking service when it is not running yet. The origin
        // only steers the estimate; it is not recorded as survey data (often picked at home).
        container.tracking.setTrip(Trip(destinationId, settings.value.alarmStopsBefore, originId))
    }

    /** One cancel for the trip and the live search: the trip, its alarm, the tracking and the chosen places all end. */
    fun cancelTrip() {
        // The places go first: the trip watcher below must see a cancel, not an arrival.
        session.tripPlaces.value = ir.metroyab.session.TripPlaces()
        container.tracking.setTrip(null)
        stopTracking()
    }

    init {
        // The metro part of a mixed way ended by arriving (not cancelled): the way goes on from that station, so the
        // plan on the trip screen shows what is left (where to go and which stations) instead of the whole way again.
        viewModelScope.launch {
            var previous: Trip? = null
            trip.collect { now ->
                val ended = previous
                previous = now
                if (ended == null || now != null) return@collect
                val destination = session.tripPlaces.value.destination ?: return@collect
                if (destination.stationId == ended.destinationId) return@collect
                val station = reference.value?.network?.stationById?.get(ended.destinationId) ?: return@collect
                session.tripPlaces.update { it.copy(origin = ir.metroyab.planner.Place(station.nameFa, station.lat ?: 0.0, station.lon ?: 0.0, station.id)) }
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
            val dir = getApplication<Application>().getExternalFilesDir("exports") ?: return@launch
            val file = container.journal.export(
                dir = dir,
                deviceId = container.settings.deviceId(),
                appVersion = appVersion,
                referenceDataVersion = reference.value?.dataVersion,
                activeSessionId = tracking.value.sessionId,
                stationName = { id -> reference.value?.network?.stationById?.get(id)?.nameFa },
                lineName = { id -> reference.value?.network?.lineById?.get(id)?.nameFa },
            )
            _events.send(if (file != null) UiEvent.Exported(file) else UiEvent.NothingToExport)
        }
    }

    fun deleteExported() {
        viewModelScope.launch { _events.send(UiEvent.Deleted(container.journal.deleteExported())) }
    }
}
