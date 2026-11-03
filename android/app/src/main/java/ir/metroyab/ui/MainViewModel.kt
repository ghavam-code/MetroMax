package ir.metroyab.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.metroyab.BuildConfig
import ir.metroyab.MetroApp
import ir.metroyab.data.journal.JournalStats
import ir.metroyab.data.journal.MarkKind
import ir.metroyab.data.reference.ReferenceData
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.engine.Trip
import ir.metroyab.schedule.ScheduleAdvisor
import ir.metroyab.tracking.TrackingMode
import ir.metroyab.tracking.TrackingState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

/** Shared by all tabs: exposes app state and forwards user actions. */
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as MetroApp).container

    private val _reference = MutableStateFlow<ReferenceData?>(null)
    val reference: StateFlow<ReferenceData?> = _reference.asStateFlow()

    val tracking: StateFlow<TrackingState> = container.tracking.state
    val trip: StateFlow<Trip?> = container.tracking.trip

    val settings: StateFlow<AppSettings> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** Timetable calculations for screens that are not tracking (trip preview, tapped station). */
    val advisor: StateFlow<ScheduleAdvisor?> = _reference
        .map { ref -> ref?.takeIf { !it.timetable.isEmpty }?.let { ScheduleAdvisor(it.network, it.timetable) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val journalStats: StateFlow<JournalStats?> =
        container.journal.stats.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _deviceId = MutableStateFlow<String?>(null)
    val deviceId: StateFlow<String?> = _deviceId.asStateFlow()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val appVersion: String = BuildConfig.VERSION_NAME

    init {
        viewModelScope.launch { _reference.value = container.reference.get() }
        viewModelScope.launch { _deviceId.value = container.settings.deviceId() }
    }

    fun startTracking(mode: TrackingMode = TrackingMode.TRIP) = container.tracking.start(mode)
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
