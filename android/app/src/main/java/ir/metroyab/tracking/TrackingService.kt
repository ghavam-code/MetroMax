package ir.metroyab.tracking

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import ir.metroyab.MetroApp
import ir.metroyab.data.journal.MarkKind
import ir.metroyab.data.journal.SessionMode
import ir.metroyab.data.reference.ReferenceData
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.engine.EngineEvent
import ir.metroyab.engine.Estimate
import ir.metroyab.engine.TrackingEngine
import ir.metroyab.notify.ArrivalAlerts
import ir.metroyab.notify.DestinationAlarm
import ir.metroyab.notify.LiveNotification
import ir.metroyab.notify.Notifications
import ir.metroyab.notify.OverlayBanner
import ir.metroyab.sensors.MotionSensor
import ir.metroyab.sensors.PressureSensor
import ir.metroyab.util.Permissions
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service (type "location") that runs while the user tracks a ride or surveys.
 * Loop: scan cells -> engine -> journal -> notifications, every few seconds.
 * The engine and all state live on the main thread; scanning and DB work suspend.
 */
class TrackingService : LifecycleService() {

    private val container by lazy { (application as MetroApp).container }
    private val controller get() = container.tracking

    private lateinit var liveNotification: LiveNotification
    private lateinit var arrivals: ArrivalAlerts
    private lateinit var alarm: DestinationAlarm
    private lateinit var overlay: OverlayBanner
    private lateinit var motion: MotionSensor
    private lateinit var pressure: PressureSensor

    private var loopJob: Job? = null
    private var engine: TrackingEngine? = null
    private var reference: ReferenceData? = null
    private var settings = AppSettings()
    private var mode = TrackingMode.TRIP
    private var sessionId: String? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var destinationReached = false

    override fun onCreate() {
        super.onCreate()
        liveNotification = LiveNotification(this)
        overlay = OverlayBanner(this)
        arrivals = ArrivalAlerts(this, overlay)
        alarm = DestinationAlarm(this, onStopped = ::onAlarmStopped)
        motion = MotionSensor(this)
        pressure = PressureSensor(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> shutdown()
            ACTION_STOP_ALARM -> {
                alarm.stop()
                // Sent by a stale notification/AlarmActivity while not tracking: don't linger.
                if (loopJob == null) stopSelf()
            }
            else -> {
                val requested = intent?.getStringExtra(EXTRA_MODE)
                    ?.let { runCatching { TrackingMode.valueOf(it) }.getOrNull() } ?: TrackingMode.TRIP
                if (!goForeground()) return START_NOT_STICKY
                begin(requested)
            }
        }
        // A killed tracking session is not resumed automatically: Android does not allow
        // starting a location service from the background anyway.
        return START_NOT_STICKY
    }

    private fun goForeground(): Boolean {
        if (!Permissions.hasLocation(this)) {
            controller.publish { it.copy(problem = TrackingProblem.NO_LOCATION_PERMISSION, running = false) }
            stopSelf()
            return false
        }
        return try {
            ServiceCompat.startForeground(
                this, Notifications.ID_LIVE,
                liveNotification.build(controller.state.value, reference?.network),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
            true
        } catch (e: RuntimeException) {
            Log.e(TAG, "cannot start foreground service", e)
            stopSelf()
            false
        }
    }

    private fun begin(requested: TrackingMode) {
        if (loopJob?.isActive == true) {
            if (requested != mode) lifecycleScope.launch { switchMode(requested) }
            return
        }
        mode = requested
        loopJob = lifecycleScope.launch {
            settings = container.settings.current()
            val ref = container.reference.get()
            reference = ref
            val eng = TrackingEngine(ref.network, ref.knowledge)
            engine = eng
            motion.start()
            pressure.start()
            acquireWakeLock()
            openSessionIfNeeded()
            controller.publish {
                TrackingState(running = true, mode = mode, sessionId = sessionId, hasCellData = eng.hasCellData)
            }

            launch { container.settings.settings.collect { settings = it } }
            launch {
                controller.trip.collect { trip ->
                    if (trip == null) eng.clearTrip() else handleEvents(eng.startTrip(trip))
                    controller.publish { it.copy(estimate = eng.currentEstimate()) }
                    refreshNotification()
                }
            }
            launch { controller.commands.collect { handle(it, eng) } }

            while (isActive) {
                val started = SystemClock.elapsedRealtime()
                scanOnce(eng)
                val elapsed = SystemClock.elapsedRealtime() - started
                delay((settings.scanIntervalSeconds * 1000L - elapsed).coerceAtLeast(MIN_GAP_MS))
            }
        }
    }

    private suspend fun scanOnce(eng: TrackingEngine) {
        val snapshot = container.scanner.scan()
        val reading = motion.reading.value
        val update = eng.onScan(snapshot, reading)
        val recorded = sessionId?.let { sid ->
            runCatching { container.journal.record(sid, snapshot, reading, pressure.latestHpa) }
                .onFailure { Log.e(TAG, "journal write failed", it) }
                .isSuccess && snapshot.cells.isNotEmpty()
        } ?: false
        val problem = when {
            !Permissions.hasLocation(this) -> TrackingProblem.NO_LOCATION_PERMISSION
            snapshot.cells.isEmpty() -> TrackingProblem.NO_CELLS
            else -> null
        }
        controller.publish {
            it.copy(
                estimate = update.estimate, snapshot = snapshot, motion = reading,
                pressureHpa = pressure.latestHpa, problem = problem,
                recordedScans = it.recordedScans + if (recorded) 1 else 0,
            )
        }
        handleEvents(update.events)
        refreshNotification()
    }

    private suspend fun handle(command: TrackingCommand, eng: TrackingEngine) {
        when (command) {
            is TrackingCommand.Mark -> {
                sessionId?.let { container.journal.mark(it, command.stationId, command.kind) }
                if (command.kind == MarkKind.CONFIRM_NO) eng.rejectStation(command.stationId)
                else handleEvents(eng.confirmStation(command.stationId))
                controller.publish {
                    it.copy(
                        estimate = eng.currentEstimate(),
                        marks = it.marks + 1,
                        lastMarkStationId = command.stationId,
                    )
                }
                refreshNotification()
            }
        }
    }

    private fun handleEvents(events: List<EngineEvent>) {
        val network = reference?.network ?: return
        for (event in events) {
            when (event) {
                is EngineEvent.Arrived -> arrivals.onArrived(network, event.stationId, event.nextStationId, settings)
                is EngineEvent.PreAlarm -> alarm.preAlarm(network, event.destinationId, event.stopsLeft, settings)
                is EngineEvent.DestinationReached -> {
                    destinationReached = true
                    alarm.ring(network, event.destinationId, settings)
                    controller.publish { it.copy(alarmRinging = true) }
                }
            }
        }
    }

    private suspend fun switchMode(requested: TrackingMode) {
        closeSession()
        // A stop may have arrived while the session was being closed.
        if (loopJob?.isActive != true) return
        mode = requested
        openSessionIfNeeded()
        if (loopJob?.isActive != true) {
            closeSession()
            return
        }
        controller.publish { it.copy(mode = mode, sessionId = sessionId, recordedScans = 0, marks = 0) }
        refreshNotification()
    }

    private suspend fun openSessionIfNeeded() {
        val record = mode == TrackingMode.SURVEY || settings.recordTrips
        if (!record || sessionId != null) return
        sessionId = container.journal.startSession(
            if (mode == TrackingMode.SURVEY) SessionMode.SURVEY else SessionMode.TRIP,
        )
    }

    private suspend fun closeSession() {
        val sid = sessionId ?: return
        sessionId = null
        container.journal.endSession(sid)
    }

    /** Called by [DestinationAlarm] after the user's stop or its own time-out. */
    private fun onAlarmStopped() {
        controller.publish { it.copy(alarmRinging = false) }
        if (destinationReached) {
            destinationReached = false
            controller.clearTrip()
        }
        refreshNotification()
    }

    @SuppressLint("MissingPermission")
    private fun refreshNotification() {
        if (loopJob == null) return
        val notification = liveNotification.build(controller.state.value, reference?.network)
        NotificationManagerCompat.from(this).notify(Notifications.ID_LIVE, notification)
    }

    private fun acquireWakeLock() {
        // Without it the CPU sleeps with the screen off and scans stop in the pocket.
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "metroyab:tracking")
            .apply { acquire(MAX_TRACKING_MS) }
    }

    private fun shutdown() {
        val sid = sessionId
        sessionId = null
        if (sid != null) container.appScope.launch { container.journal.endSession(sid) }
        loopJob?.cancel()
        loopJob = null
        engine = null
        motion.stop()
        pressure.stop()
        alarm.stop()
        overlay.dismiss()
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        destinationReached = false
        // A trip ends with the tracking; otherwise its alarm would ring again on a later ride.
        controller.clearTrip()
        controller.publish {
            it.copy(running = false, sessionId = null, alarmRinging = false, estimate = Estimate.Empty, snapshot = null)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (loopJob != null || sessionId != null) shutdown()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TrackingService"
        const val ACTION_START = "ir.metroyab.action.START"
        const val ACTION_STOP = "ir.metroyab.action.STOP"
        const val ACTION_STOP_ALARM = "ir.metroyab.action.STOP_ALARM"
        const val EXTRA_MODE = "mode"

        private const val MIN_GAP_MS = 500L
        private const val MAX_TRACKING_MS = 4 * 60 * 60 * 1000L
    }
}
