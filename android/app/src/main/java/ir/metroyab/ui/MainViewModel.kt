package ir.metroyab.ui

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
import ir.metroyab.tracking.TrackingMode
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

    /** Invite code from a link the app was opened with (the profile section fills it in). */
    val pendingInvite = session.pendingInvite

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val appVersion: String = BuildConfig.VERSION_NAME

    fun startTracking(mode: TrackingMode = TrackingMode.TRIP) = container.tracking.start(mode)

    /** Was a ride being tracked when the survey started (stopping the survey resumes it). */
    private var rideBeforeSurvey = false

    fun startSurvey() {
        rideBeforeSurvey = tracking.value.running && tracking.value.mode == TrackingMode.TRIP
        container.tracking.start(TrackingMode.SURVEY)
    }

    /** Ends data collection only: a ride that was being tracked goes on (separate switches). */
    fun stopSurvey() {
        if (rideBeforeSurvey) container.tracking.start(TrackingMode.TRIP) else container.tracking.stop()
        rideBeforeSurvey = false
    }
    fun stopTracking() = container.tracking.stop()
    fun stopAlarm() = container.tracking.stopAlarm()

    fun startTrip(destinationId: Int, originId: Int?) {
        // setTrip also starts the tracking service when it is not running yet. The origin
        // only steers the estimate; it is not recorded as survey data (often picked at home).
        container.tracking.setTrip(Trip(destinationId, settings.value.alarmStopsBefore, originId))
    }

    fun cancelTrip() = container.tracking.setTrip(null)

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
            )
            _events.send(if (file != null) UiEvent.Exported(file) else UiEvent.NothingToExport)
        }
    }

    fun deleteExported() {
        viewModelScope.launch { _events.send(UiEvent.Deleted(container.journal.deleteExported())) }
    }
}
