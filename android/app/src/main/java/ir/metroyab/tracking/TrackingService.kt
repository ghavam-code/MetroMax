package ir.metroyab.tracking

import ir.metroyab.online.UploadWorker
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import ir.metroyab.BuildConfig
import ir.metroyab.MetroApp
import ir.metroyab.data.journal.EventType
import ir.metroyab.data.reference.ReferenceData
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.engine.Estimate
import ir.metroyab.engine.TrackingEngine
import ir.metroyab.engine.Trip
import ir.metroyab.model.MotionReading
import ir.metroyab.model.TransitMode
import ir.metroyab.notify.ArrivalAlerts
import ir.metroyab.notify.DestinationAlarm
import ir.metroyab.notify.LiveNotification
import ir.metroyab.notify.Notifications
import ir.metroyab.notify.OverlayBanner
import ir.metroyab.notify.Speaker
import ir.metroyab.notify.WarningAlerts
import ir.metroyab.sensors.GpsTracker
import ir.metroyab.sensors.PressureSensor
import ir.metroyab.sensors.WalkReading
import ir.metroyab.tracking.contract.TrackingActions
import ir.metroyab.tracking.contract.TrackingMode
import ir.metroyab.tracking.contract.TrackingProblem
import ir.metroyab.tracking.contract.TrackingState
import ir.metroyab.util.Permissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service (type "location") that runs while the user tracks a ride or surveys.
 * Loop: scan cells -> engine -> journal -> notifications, every few seconds.
 * The engine and all state live on the main thread; scanning and DB work suspend.
 *
 * The service only conducts. The parts have their own classes: [RideLog] (journal session and events),
 * [ir.metroyab.tracking.alarm.AlarmSession] (the alarm that rings and its answers), [BrtWatch] (BRT stops, GPS dot, learning), [ScheduleWatch]
 * (train matching, ETAs), [ScreenEventLog], and the watchers of RideWatchers.kt.
 */
class TrackingService : LifecycleService(), RideHost {

    private val container by lazy { (application as MetroApp).container }
    private val controller get() = container.tracking

    private lateinit var liveNotification: LiveNotification
    private lateinit var arrivals: ArrivalAlerts
    private lateinit var speaker: Speaker
    private lateinit var alarm: DestinationAlarm
    private lateinit var overlay: OverlayBanner
    private lateinit var warnings: WarningAlerts
    private lateinit var pressure: PressureSensor
    private lateinit var gps: GpsPolicy
    private lateinit var rideLog: RideLog
    private lateinit var brt: BrtWatch
    private lateinit var schedule: ScheduleWatch
    private lateinit var screenLog: ScreenEventLog
    private val ring = ir.metroyab.tracking.alarm.AlarmSession()
    private lateinit var events: RideEvents
    private lateinit var commands: RideCommands
    private lateinit var answers: AlarmAnswers

    private var loopJob: Job? = null

    /** Metro (cells); always present while tracking. */
    private var engine: TrackingEngine? = null

    /** BRT (GPS first, cells as fallback); null when the data has no BRT line. */
    private var brtEngine: TrackingEngine? = null
    private val arbiter = ModeArbiter()
    override var reference: ReferenceData? = null
        private set
    override var settings = AppSettings()
        private set
    override val context: Context get() = this

    /** The two independent switches: station tracking and data collection. */
    override var tripOn = false
        private set
    private var surveyOn = false

    /** Data is being collected on a bus line: the satellite receiver helps place the marks. */
    override var surveyOnBrtLine = false
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var scans: ScanJournal
    private val leftMetro = LeftMetroWatchdog()
    private lateinit var checks: ScanChecks
    private val pacer = ScanPacer()

    /** The interval the loop waits now, to log when the pacer changes it. */
    private var pacedMs = 0L
    private val notificationGate = ChangeGate<List<Any?>>()

    override fun onCreate() {
        super.onCreate()
        liveNotification = LiveNotification(this)
        overlay = OverlayBanner(this)
        speaker = Speaker(this)
        arrivals = ArrivalAlerts(this, overlay, speaker)
        alarm = DestinationAlarm(this, speaker, onStopped = { gaveUp -> answers.onAlarmStopped(gaveUp) })
        warnings = WarningAlerts(this)
        pressure = PressureSensor(this)
        rideLog = RideLog(container.journal, container.appScope, { settings }) { UploadWorker.uploadSoon(applicationContext) }
        scans = ScanJournal(this, container.journal, rideLog, warnings)
        checks = ScanChecks(this, controller, rideLog, warnings, container.settings, container.appScope)
        brt = BrtWatch(container.journal, container.appScope, rideLog)
        gps = GpsPolicy(GpsTracker(this), brt)
        schedule = ScheduleWatch(controller, rideLog) { brt.hopsS.toList() }
        screenLog = ScreenEventLog(this, rideLog)
        events = RideEvents(this, controller, rideLog, ring, alarm, arrivals, warnings, brt, schedule)
        answers = AlarmAnswers(this, controller, ring, alarm, events) { stopFeature(TrackingMode.TRIP) }
        commands = RideCommands(this, controller, container.journal, rideLog, arrivals, brt, schedule, events, gps.tracker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            TrackingActions.ACTION_STOP -> {
                // With a feature: only that switch goes off; without: everything.
                val feature = intent.getStringExtra(TrackingActions.EXTRA_MODE)?.let { runCatching { TrackingMode.valueOf(it) }.getOrNull() }
                if (feature == null) shutdown() else stopFeature(feature)
            }
            TrackingActions.ACTION_STOP_ALARM -> {
                answers.stopByUser(trackingRunning = loopJob != null)
                // Sent by a stale notification/AlarmActivity while not tracking: don't linger.
                if (loopJob == null) stopSelf()
            }
            TrackingActions.ACTION_MISSED_ANSWER -> {
                answers.answerMissed(intent.getBooleanExtra(TrackingActions.EXTRA_REROUTE, false), trackingRunning = loopJob != null)
                if (loopJob == null) stopSelf()
            }
            TrackingActions.ACTION_FEEDBACK -> {
                // Yes/No pressed on the arrival notification (works with the phone locked).
                val station = intent.getIntExtra(TrackingActions.EXTRA_STATION, -1)
                if (station >= 0) controller.feedback(station, intent.getBooleanExtra(TrackingActions.EXTRA_CORRECT, false))
                if (loopJob == null) stopSelf()
            }
            else -> {
                val requested = intent?.getStringExtra(TrackingActions.EXTRA_MODE)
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

    private fun sessionMode() = if (surveyOn) TrackingMode.SURVEY else TrackingMode.TRIP
    private fun primaryMode() = if (tripOn) TrackingMode.TRIP else TrackingMode.SURVEY

    // ---- starting, the loop

    private fun begin(requested: TrackingMode) {
        when (requested) {
            TrackingMode.TRIP -> tripOn = true
            TrackingMode.SURVEY -> surveyOn = true
        }
        if (loopJob?.isActive == true) {
            lifecycleScope.launch { applyFeatures() }
            return
        }
        rideLog.mode = sessionMode()
        loopJob = lifecycleScope.launch {
            settings = container.settings.current()
            // Without the metro data nothing can be tracked: end cleanly rather than linger as a silent service.
            val ref = try {
                container.reference.get()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "reference data unavailable", e)
                shutdown()
                return@launch
            }
            reference = ref
            // The metro alone, exactly as before BRT existed; the BRT in an engine of its own.
            val eng = TrackingEngine(ref.metro, ref.knowledge)
            ref.brt?.let { brt.start(it) }
            schedule.start(ref)
            engine = eng
            pressure.start()
            acquireWakeLock()
            safely("open session") { rideLog.openIfNeeded() }
            logStart(ref.dataVersion, ref.knowledge.servingCellCount)
            controller.publish {
                TrackingState(running = true, trackingOn = tripOn, surveyOn = surveyOn, mode = primaryMode(),
                    sessionId = rideLog.sessionId, hasCellData = eng.hasCellData)
            }
            screenLog.register()

            launch { container.settings.settings.collect { settings = it } }
            launch { controller.trip.collect { safely("trip") { onTripChanged(it, eng, ref) } } }
            launch { controller.commands.collect { safely("command") { commands.handle(it, eng) } } }

            while (isActive) {
                val started = SystemClock.elapsedRealtime()
                try {
                    scanOnce(eng)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Never let one bad scan end the tracking; keep the reason for the PC.
                    Log.e(TAG, "scan failed", e)
                    rideLog.log(EventType.ERROR, detail = e.toString().take(300))
                }
                val elapsed = SystemClock.elapsedRealtime() - started
                delay((nextIntervalMs() - elapsed).coerceAtLeast(MIN_GAP_MS))
            }
        }
    }

    /** Runs one step of the ride; a failure is logged with the ride and never ends the tracking. */
    private suspend fun safely(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "$what failed", e)
            rideLog.log(EventType.ERROR, detail = "$what: " + e.toString().take(250))
        }
    }

    /** The trip was set or cleared (by the user, or by the end of it): the engine follows. */
    private fun onTripChanged(trip: Trip?, eng: TrackingEngine, ref: ReferenceData) {
        if (trip == null) {
            if (active().currentEstimate().trip != null) rideLog.log(EventType.TRIP_CLEARED)
            eng.clearTrip()
            brtEngine?.clearTrip()
            gps.resetTrip()
            ring.reset()
        } else {
            gps.resetTrip()
            // A new trip (also "plan again"): no alarm of the old one, and the wrong-way mute is lifted.
            if (!alarm.isRinging) ring.reset()
            rideLog.log(EventType.TRIP_SET, trip.destinationId, detail = "origin=${trip.originId} alarm=${trip.alarmStopsBefore}")
            if (trip.originId?.let(eng::keepsPositionAgainst) == true) {
                val here = eng.currentEstimate()
                rideLog.log(EventType.ORIGIN_IGNORED, trip.originId, detail = "at=${here.stationId} p=${here.probability}")
            }
            // The trip runs in the engine of its destination (metro + BRT trips: later).
            val brtEng = brtEngine
            val (target, other) = if (brtEng != null && ref.brt?.stationById?.containsKey(trip.destinationId) == true)
                brtEng to eng else eng to brtEng
            other?.clearTrip()
            events.handle(target.startTrip(trip))
        }
        controller.publish { it.copy(estimate = active().currentEstimate()) }
        refreshNotification()
    }

    private suspend fun scanOnce(eng: TrackingEngine) {
        checks.stall()
        val locationOn = scans.locationOn()
        val snapshot = container.scanner.scan()
        scans.noteCells(snapshot)
        val fix = gps.fix
        // Tracking is for the metro only. The GPS does not place the user on a bus line: it gives the
        // map a separate pulsing dot on the nearest BRT stop within BRT_SNAP_M.
        val update = eng.onScan(snapshot)
        val now = snapshot.timeMillis
        if (update.estimate.knownServing > 0) brt.metroHeardAt = now
        val brtStop = brt.nearStop(fix, now)
        val transit = TransitMode.METRO
        gps.afterScan(reference?.metro, update.estimate, now, tripOn, surveyOn, surveyOnBrtLine)?.let { id ->
            reference?.metro?.let { arrivals.onNear(it, id, settings) }
        }
        brt.learnCells(fix, snapshot, now)
        val steps = WalkReading.None
        // Recorded per scan: the radio's standing/moving (the train), nothing from step sensors.
        val reading = MotionReading(update.estimate.motion, null, 0L)
        checks.expireFeedback()
        val recorded = scans.record(snapshot, reading, pressure.latestHpa, update.estimate, fix)
        val problem = scans.problem(locationOn, snapshot)
        events.handle(update.events)
        events.tick(now)
        checks.walking(update.estimate, steps)
        // Still on the way: a known metro cell, or the GPS at a BRT stop.
        if (checkLeftMetro(update.estimate.knownServing + if (brtStop != null) 1 else 0)) return
        // One state update per scan (every update compares and re-emits the whole state).
        val estimate = active().currentEstimate()
        val info = schedule.info(estimate)
        controller.publish {
            it.copy(
                estimate = estimate, snapshot = snapshot, motion = reading, walk = steps,
                pressureHpa = pressure.latestHpa, problem = problem,
                schedule = info ?: it.schedule.takeIf { transit == TransitMode.METRO },
                recordedScans = it.recordedScans + if (recorded) 1 else 0,
                transit = transit, gpsOn = gps.isOn, gps = gps.latest,
                brtStopId = brtStop?.first, brtStopDistanceM = brtStop?.second,
            )
        }
        refreshNotification()
    }

    /** The wait between two scans: the user's interval, longer while the metro is silent (see [ScanPacer]). */
    private fun nextIntervalMs(): Long {
        val base = settings.scanIntervalSeconds * 1000L
        val interval = pacer.intervalMs(base, leftMetro.silentMs(SystemClock.elapsedRealtime()))
        if (interval != pacedMs) {
            if (pacedMs != 0L) rideLog.log(EventType.SCAN_PACE, value = interval / 1000.0)
            pacedMs = interval
        }
        return interval
    }

    // ---- engines

    /** The engine whose mode is active (BRT only while the arbiter says so). */
    override fun activeEngine(): TrackingEngine? =
        if (controller.state.value.transit == TransitMode.BRT) brtEngine ?: engine else engine

    private fun active(): TrackingEngine = checkNotNull(activeEngine()) { "not tracking" }

    /** The engine whose network has [stationId] (metro or BRT). */
    override fun engineOf(stationId: Int): TrackingEngine? =
        if (reference?.brt?.stationById?.containsKey(stationId) == true) brtEngine else engine

    // ---- watchers (each one's log and warning)

    /** Walking at a station: logged, and a warning on getting off early (see [WalkWatcher]). */
    /**
     * Stops tracking with a notification once the user has left the metro (see
     * [LeftMetroWatchdog]), so the battery is not drained. Trip mode only: a survey may be on
     * unmapped lines on purpose. True when stopped.
     */
    private fun checkLeftMetro(heard: Int): Boolean {
        if (!tripOn || surveyOn || reference?.knowledge?.isEmpty != false) return false
        if (!leftMetro.onScan(heard, SystemClock.elapsedRealtime())) return false
        rideLog.log(EventType.AUTO_STOP, detail = "no_metro_cells_${leftMetro.limitMs / 60_000}min")
        warnings.autoStopped()
        shutdown()
        return true
    }

    // ---- features, session, shutdown

    /** One feature went on or off: the journal session follows (a survey while collecting) and the UI is told. */
    private suspend fun applyFeatures() {
        if (sessionMode() != rideLog.mode) {
            rideLog.closeForModeSwitch()
            // A stop may have arrived while the session was being closed.
            if (loopJob?.isActive != true) return
            rideLog.mode = sessionMode()
            rideLog.openIfNeeded()
            if (loopJob?.isActive != true) {
                rideLog.closeForModeSwitch()
                return
            }
            controller.publish { it.copy(sessionId = rideLog.sessionId, recordedScans = 0, marks = 0) }
        }
        controller.publish { it.copy(trackingOn = tripOn, surveyOn = surveyOn, mode = primaryMode()) }
        refreshNotification()
    }

    /** Switches [feature] off; the other one goes on running, and the service ends when none is left. */
    private fun stopFeature(feature: TrackingMode) {
        when (feature) {
            TrackingMode.TRIP -> {
                tripOn = false
                // Tracking ends with its trip and alarm, as before; data collection is untouched.
                alarm.stop()
                ring.reset()
                controller.clearTrip()
                events.reset(); leftMetro.reset(); checks.reset()
                gps.stop()
            }
            TrackingMode.SURVEY -> { surveyOn = false; surveyOnBrtLine = false }
        }
        if (!tripOn && !surveyOn) { shutdown(); return }
        notificationGate.reset()
        lifecycleScope.launch { applyFeatures() }
    }

    private fun logStart(dataVersion: String?, knownCells: Int) = rideLog.log(
        EventType.START,
        detail = "mode=${rideLog.mode} app=${BuildConfig.VERSION_NAME} data=$dataVersion known_cells=$knownCells " +
            "interval=${settings.scanIntervalSeconds}s ask=${settings.askFeedback} " +
            "battery_exempt=${Permissions.isIgnoringBatteryOptimizations(this)} " +
            "oem_confirmed=${settings.oemBackgroundConfirmed} sdk=${Build.VERSION.SDK_INT}",
    )

    /** Re-posts the live notification when what it shows changed. */
    @SuppressLint("MissingPermission")
    override fun refreshNotification() {
        if (loopJob == null) return
        val state = controller.state.value
        if (!notificationGate.changed(liveNotification.contentKey(state))) return
        NotificationManagerCompat.from(this).notify(Notifications.ID_LIVE, liveNotification.build(state, reference?.network))
    }

    private fun acquireWakeLock() {
        // Without it the CPU sleeps with the screen off and scans stop in the pocket.
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "metroyab:tracking")
            .apply { acquire(MAX_TRACKING_MS) }
    }

    private fun shutdown() {
        rideLog.end()
        // The ride may have earned a new rank: said right away, not only when the champions screen is opened.
        container.appScope.launch { runCatching { delay(2_000); container.checkRank() } }
        screenLog.unregister()
        loopJob?.cancel()
        loopJob = null
        engine = null
        brtEngine = null
        gps.stop()
        arbiter.reset()
        brt.reset()
        tripOn = false; surveyOn = false; surveyOnBrtLine = false
        schedule.reset()
        pressure.stop()
        alarm.stop()
        overlay.dismiss()
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        ring.reset()
        events.reset()
        leftMetro.reset()
        pacedMs = 0L
        checks.reset()
        notificationGate.reset()
        // A trip ends with the tracking; otherwise its alarm would ring again on a later ride.
        controller.clearTrip()
        controller.publish {
            it.copy(running = false, sessionId = null, alarmRinging = false, overshoot = emptyList(), missed = null, estimate = Estimate.Empty, snapshot = null,
                pendingFeedback = null, schedule = null, passedStationIds = emptyList(), notes = 0,
                transit = TransitMode.METRO, gpsOn = false, gps = null, trackingOn = false, surveyOn = false,
                brtStopId = null, brtStopDistanceM = null)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (loopJob != null || rideLog.sessionId != null) shutdown()
        gps.release()
        speaker.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TrackingService"
        private const val MIN_GAP_MS = 500L
        private const val MAX_TRACKING_MS = 4 * 60 * 60 * 1000L
    }
}
