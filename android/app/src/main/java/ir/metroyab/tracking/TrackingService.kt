package ir.metroyab.tracking

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import ir.metroyab.BuildConfig
import ir.metroyab.MetroApp
import ir.metroyab.data.journal.EventType
import ir.metroyab.data.journal.MarkKind
import ir.metroyab.data.journal.SessionMode
import ir.metroyab.data.reference.ReferenceData
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.engine.EngineEvent
import ir.metroyab.engine.Estimate
import ir.metroyab.engine.TrackingEngine
import ir.metroyab.engine.TransferGuide
import ir.metroyab.notify.ArrivalAlerts
import ir.metroyab.notify.DestinationAlarm
import ir.metroyab.notify.LiveNotification
import ir.metroyab.notify.Notifications
import ir.metroyab.notify.OverlayBanner
import ir.metroyab.notify.WarningAlerts
import ir.metroyab.schedule.ScheduleAdvisor
import ir.metroyab.schedule.TehranClock
import ir.metroyab.schedule.TrainMatcher
import ir.metroyab.sensors.PressureSensor
import ir.metroyab.sensors.StepSource
import ir.metroyab.sensors.WalkReading
import ir.metroyab.sensors.WalkSensor
import ir.metroyab.model.MotionReading
import ir.metroyab.model.MotionState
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
 */
class TrackingService : LifecycleService() {

    private val container by lazy { (application as MetroApp).container }
    private val controller get() = container.tracking

    private lateinit var liveNotification: LiveNotification
    private lateinit var arrivals: ArrivalAlerts
    private lateinit var alarm: DestinationAlarm
    private lateinit var overlay: OverlayBanner
    private lateinit var warnings: WarningAlerts
    private lateinit var walk: WalkSensor
    private lateinit var pressure: PressureSensor

    private var loopJob: Job? = null
    private var engine: TrackingEngine? = null
    private var matcher: TrainMatcher? = null
    private var advisor: ScheduleAdvisor? = null
    private var reference: ReferenceData? = null
    private var settings = AppSettings()
    private var mode = TrackingMode.TRIP
    private var sessionId: String? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var destinationReached = false
    private var lastScanAt = 0L
    private var stallWarned = false
    private var locationWasOn = true
    private var hadCells = true
    /** Last arrival (station, time), to spot stations the train ran through. */
    private var lastArrival: Pair<Int, Long>? = null
    /** The last arrival came from a previous station (false: where the session started). */
    private var lastArrivalRode = false
    /** Since when no known metro cell has been heard (0 = one is heard now). */
    private var noMetroSince = 0L

    override fun onCreate() {
        super.onCreate()
        liveNotification = LiveNotification(this)
        overlay = OverlayBanner(this)
        arrivals = ArrivalAlerts(this, overlay)
        alarm = DestinationAlarm(this, onStopped = ::onAlarmStopped)
        warnings = WarningAlerts(this)
        walk = WalkSensor(this)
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
            ACTION_FEEDBACK -> {
                // Yes/No pressed on the arrival notification (works with the phone locked).
                val station = intent.getIntExtra(EXTRA_STATION, -1)
                if (station >= 0) controller.feedback(station, intent.getBooleanExtra(EXTRA_CORRECT, false))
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
            if (!ref.timetable.isEmpty) {
                matcher = TrainMatcher(ref.network, ref.timetable)
                advisor = ScheduleAdvisor(ref.network, ref.timetable)
            }
            engine = eng
            walk.start()
            pressure.start()
            acquireWakeLock()
            openSessionIfNeeded()
            logStart(ref.dataVersion, ref.knowledge.servingCellCount)
            controller.publish {
                TrackingState(running = true, mode = mode, sessionId = sessionId, hasCellData = eng.hasCellData)
            }
            registerScreenReceiver()

            launch { container.settings.settings.collect { settings = it } }
            launch {
                controller.trip.collect { trip ->
                    if (trip == null) {
                        if (eng.currentEstimate().trip != null) log(EventType.TRIP_CLEARED)
                        eng.clearTrip()
                    } else {
                        log(EventType.TRIP_SET, trip.destinationId, detail = "origin=${trip.originId} alarm=${trip.alarmStopsBefore}")
                        if (trip.originId?.let(eng::keepsPositionAgainst) == true) {
                            val here = eng.currentEstimate()
                            log(EventType.ORIGIN_IGNORED, trip.originId, detail = "at=${here.stationId} p=${here.probability}")
                        }
                        handleEvents(eng.startTrip(trip))
                    }
                    controller.publish { it.copy(estimate = eng.currentEstimate()) }
                    refreshNotification()
                }
            }
            launch { controller.commands.collect { handle(it, eng) } }

            while (isActive) {
                val started = SystemClock.elapsedRealtime()
                try {
                    scanOnce(eng)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Never let one bad scan end the tracking; keep the reason for the PC.
                    Log.e(TAG, "scan failed", e)
                    log(EventType.ERROR, detail = e.toString().take(300))
                }
                val elapsed = SystemClock.elapsedRealtime() - started
                delay((settings.scanIntervalSeconds * 1000L - elapsed).coerceAtLeast(MIN_GAP_MS))
            }
        }
    }

    private suspend fun scanOnce(eng: TrackingEngine) {
        checkStall()
        val locationOn = Permissions.isLocationEnabled(this)
        if (locationWasOn != locationOn) {
            // Keep running either way; cells come back by themselves once location is on again.
            if (!locationOn) warnings.locationOff() else warnings.cancel()
            log(if (locationOn) EventType.LOCATION_ON else EventType.LOCATION_OFF)
            locationWasOn = locationOn
        }
        val snapshot = container.scanner.scan()
        val hasCells = snapshot.cells.isNotEmpty()
        if (hasCells != hadCells) {
            log(if (hasCells) EventType.CELLS_BACK else EventType.NO_CELLS)
            hadCells = hasCells
        }
        val update = eng.onScan(snapshot)
        // Steps only matter at a station; on a running train the accelerometer is switched off.
        walk.setArmed(update.estimate.motion != MotionState.MOVING)
        walk.refresh()
        val steps = walk.reading.value
        // Recorded per scan: the radio's standing/moving and the walking cadence (steps/min).
        val reading = MotionReading(update.estimate.motion, steps.cadence.toFloat().takeIf { steps.source != StepSource.NONE }, 0L)
        expireFeedback()
        val recorded = sessionId?.let { sid ->
            runCatching { container.journal.record(sid, snapshot, reading, pressure.latestHpa, update.estimate) }
                .onFailure { Log.e(TAG, "journal write failed", it) }
                .isSuccess
        } ?: false
        val problem = when {
            !Permissions.hasLocation(this) -> TrackingProblem.NO_LOCATION_PERMISSION
            !locationOn -> TrackingProblem.LOCATION_OFF
            snapshot.cells.isEmpty() -> TrackingProblem.NO_CELLS
            else -> null
        }
        controller.publish {
            it.copy(
                estimate = update.estimate, snapshot = snapshot, motion = reading, walk = steps,
                pressureHpa = pressure.latestHpa, problem = problem,
                recordedScans = it.recordedScans + if (recorded) 1 else 0,
            )
        }
        handleEvents(update.events)
        checkWalking(update.estimate, steps)
        if (checkLeftMetro(update.estimate)) return
        updateSchedule()
        refreshNotification()
    }

    /** Recomputes the timetable view (train, ETAs, departures) for this moment. */
    private fun updateSchedule() {
        val adv = advisor ?: return
        val estimate = engine?.currentEstimate() ?: return
        val now = System.currentTimeMillis()
        val nowS = TehranClock.secondOfDay(now)
        // The matched train only while we can still be on it: not once the platform tells another
        // line (walking to a transfer, Mahdiyeh Nov 2026) or at a station it does not serve.
        val match = matcher?.currentMatch(nowS)?.takeIf { m ->
            (estimate.lineId == null || estimate.lineId == m.train.lineId) &&
                (estimate.stationId == null || m.train.pattern.serves(estimate.stationId))
        }
        val info = runCatching {
            adv.info(estimate.trip?.plan, estimate.stationId, match, nowS, TehranClock.dayType(now))
        }.onFailure { Log.e(TAG, "schedule failed", it) }.getOrNull()
        controller.publish { it.copy(schedule = info) }
    }

    /** Feeds an arrival to the train matcher and logs which scheduled train we seem to be on. */
    private fun matchTrain(stationId: Int, estimate: Estimate?) {
        val m = matcher ?: return
        val now = System.currentTimeMillis()
        val match = m.onArrival(stationId, estimate?.travelRouteId, TehranClock.secondOfDay(now), TehranClock.dayType(now))
            ?: return
        log(EventType.TRAIN, stationId, match.train.lineId, match.delayS.toDouble(),
            "trip=${match.train.tripNo} pattern=${match.train.pattern.id} route=${match.train.routeId} " +
                "n=${match.observations} headway=${match.headwayS} reliable=${match.reliable}")
    }

    /**
     * A station where the radio never went steady, left quickly, was run through (trains skip
     * stations to catch up a delay: Abdol Abad and Shahrak-e Shariati, Nov 2026, 65-80 s to
     * the next station and no steady signal, against a steady stretch at every real stop).
     * Judged when the next station is reached.
     */
    private fun detectPassed(stationId: Int, previousStopped: Boolean?, estimate: Estimate?) {
        val now = System.currentTimeMillis()
        val last = lastArrival
        val rodeIntoPrevious = lastArrivalRode
        lastArrival = stationId to now
        lastArrivalRode = last != null
        // Where tracking started the train may already have been leaving: no verdict there
        // (17 Shahrivar, Nov 2026, flagged "passed" 45 s after starting on the platform).
        if (!rodeIntoPrevious) return
        val (prev, at) = last ?: return
        if (prev != estimate?.previousStationId || prev == stationId) return
        val tookS = ((now - at) / 1000).toInt()
        val scheduledS = estimate.travelRouteId?.let { route -> reference?.timetable?.runTimeS(route, prev, stationId) }
        // The radio never went steady there (no stop), and the hop was short.
        val passed = previousStopped == false && tookS < PASS_MAX_S
        if (!passed) return
        log(EventType.PASSED, prev, estimate.lineId, tookS.toDouble(), "next=$stationId scheduled=$scheduledS")
        controller.publish { it.copy(passedStationIds = (it.passedStationIds - prev) + prev) }
    }

    private var walkingLogged = false
    /** Station already warned about (got off early), once per station. */
    private var gotOffWarnedAt: Int? = null

    /**
     * Walking at a station: logged, and on a trip a warning when it is not where the user
     * should get off (Ahang, Nov 2026: got off one stop early after the pre-alarm).
     */
    private fun checkWalking(estimate: Estimate, steps: WalkReading) {
        if (steps.walking != walkingLogged) {
            walkingLogged = steps.walking
            log(if (steps.walking) EventType.WALK_START else EventType.WALK_STOP, estimate.stationId, estimate.lineId,
                steps.cadence.toDouble(), "source=${steps.source}")
        }
        val network = reference?.network ?: return
        val trip = estimate.trip ?: return
        val here = estimate.stationId ?: return
        if (!steps.walking || SystemClock.elapsedRealtime() - steps.sinceElapsed < GOT_OFF_WALK_MS) return
        // Only off a train that stopped here, mid-trip: not at the origin, the transfer or the destination.
        if (!estimate.stoppedHere || estimate.previousStationId == null || gotOffWarnedAt == here) return
        if (here == trip.trip.destinationId || here == TransferGuide.next(network, trip.plan)?.stationId) return
        gotOffWarnedAt = here
        log(EventType.GOT_OFF_EARLY, here, estimate.lineId, detail = "destination=${trip.trip.destinationId} left=${trip.stopsLeft}")
        warnings.gotOffEarly(network, here, trip.trip.destinationId, trip.stopsLeft)
    }

    /**
     * The ride is over: no known metro cell for [LEFT_METRO_MS] (the user left the metro;
     * Azadegan, Nov 2026: tracking ran on at home). Stops tracking with a notification, so
     * the battery is not drained. Trip mode only: a survey may be on unmapped lines on purpose.
     * True when stopped.
     */
    private fun checkLeftMetro(estimate: Estimate): Boolean {
        if (mode != TrackingMode.TRIP || reference?.knowledge?.isEmpty != false) return false
        val now = System.currentTimeMillis()
        if (estimate.knownServing > 0) { noMetroSince = 0L; return false }
        if (noMetroSince == 0L) noMetroSince = now
        if (now - noMetroSince < LEFT_METRO_MS) return false
        log(EventType.AUTO_STOP, detail = "no_metro_cells_${LEFT_METRO_MS / 60_000}min")
        warnings.autoStopped()
        shutdown()
        return true
    }

    /** At the trip's line change: what to do there, for the arrival notification. */
    private fun transferText(stationId: Int, estimate: Estimate?): String? {
        val network = reference?.network ?: return null
        val plan = estimate?.trip?.plan ?: return null
        val t = TransferGuide.next(network, plan)?.takeIf { it.stationId == stationId } ?: return null
        val line = network.lineById[t.toLineId]?.nameFa ?: return null
        val towards = t.towardsStationId?.let { network.stationById[it]?.nameFa }
        return if (towards != null) getString(ir.metroyab.R.string.transfer_now_towards, line, towards)
        else getString(ir.metroyab.R.string.transfer_now, line)
    }

    /**
     * The loop runs every few seconds; a much longer gap means Android froze the app
     * (typical of OEM battery managers with the screen off). Warn once per session.
     */
    private fun checkStall() {
        val now = SystemClock.elapsedRealtime()
        val gap = if (lastScanAt == 0L) 0L else now - lastScanAt
        lastScanAt = now
        val limit = maxOf(STALL_MIN_MS, settings.scanIntervalSeconds * 1000L * 5)
        if (gap <= limit) return
        Log.w(TAG, "scan loop stalled for ${gap / 1000} s")
        log(EventType.STALL, value = gap / 1000.0)
        controller.publish { it.copy(stalls = it.stalls + 1) }
        // Frozen despite the user's "done": that setting evidently did not take effect.
        if (settings.oemBackgroundConfirmed) {
            container.appScope.launch { container.settings.update { it.copy(oemBackgroundConfirmed = false) } }
        }
        if (!stallWarned) {
            stallWarned = true
            warnings.scanStalled(gap / 1000)
        }
    }

    private suspend fun handle(command: TrackingCommand, eng: TrackingEngine) {
        when (command) {
            is TrackingCommand.Feedback -> {
                val sid = sessionId
                val line = controller.state.value.pendingFeedback?.takeIf { it.stationId == command.stationId }?.lineId
                arrivals.cancel()
                if (command.correct) {
                    log(EventType.FEEDBACK_YES, command.stationId, line)
                    sid?.let { container.journal.mark(it, command.stationId, MarkKind.CONFIRM_YES, line) }
                } else {
                    log(EventType.FEEDBACK_NO, command.stationId, line)
                    sid?.let { container.journal.mark(it, command.stationId, MarkKind.CONFIRM_NO, line) }
                    eng.rejectArrival(command.stationId)
                }
                command.correctedStationId?.let { real ->
                    log(EventType.FEEDBACK_CORRECTION, real, detail = "instead_of=${command.stationId}")
                    sid?.let { container.journal.mark(it, real, MarkKind.CONFIRM_YES, null) }
                    handleEvents(eng.confirmStation(real))
                }
                controller.publish { it.copy(pendingFeedback = null, estimate = eng.currentEstimate()) }
                updateSchedule()
                refreshNotification()
            }
            is TrackingCommand.Note -> {
                val estimate = eng.currentEstimate()
                log(EventType.NOTE, estimate.stationId, estimate.lineId, detail = command.text.take(NOTE_MAX_CHARS))
                controller.publish { it.copy(notes = it.notes + 1) }
            }
            is TrackingCommand.Chat -> {
                val estimate = eng.currentEstimate()
                log(EventType.CHAT, estimate.stationId, estimate.lineId, detail = "${command.roomId} ${command.text.take(NOTE_MAX_CHARS)}")
            }
            is TrackingCommand.Mark -> {
                sessionId?.let { container.journal.mark(it, command.stationId, command.kind, command.lineId) }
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
                // Stations under construction are only shown in the live notification.
                is EngineEvent.Arrived -> {
                    val estimate = engine?.currentEstimate()
                    val line = estimate?.lineId
                    log(EventType.ARRIVED, event.stationId, line, estimate?.probability,
                        "stops=${event.stops} next=${event.nextStationId} route=${estimate?.routeId} travel=${estimate?.travelRouteId}")
                    detectPassed(event.stationId, event.previousStopped, estimate)
                    matchTrain(event.stationId, estimate)
                    if (event.stops) {
                        val ask = settings.askFeedback
                        if (ask) {
                            controller.publish {
                                it.copy(pendingFeedback = FeedbackRequest(event.stationId, line, System.currentTimeMillis()))
                            }
                            log(EventType.ASK, event.stationId, line)
                        }
                        arrivals.onArrived(network, event.stationId, event.nextStationId, settings, ask, line,
                            transferText(event.stationId, estimate))
                    }
                }
                is EngineEvent.OffRoute -> {
                    log(EventType.OFF_ROUTE, event.stationId,
                        detail = "expected=${event.expectedNextId} wrong_direction=${event.wrongDirection}")
                    warnings.offRoute(network, event.stationId, event.expectedNextId, event.wrongDirection)
                }
                is EngineEvent.PreAlarm -> {
                    log(EventType.PRE_ALARM, event.destinationId, value = event.stopsLeft.toDouble())
                    alarm.preAlarm(network, event.destinationId, event.stopsLeft, settings)
                }
                is EngineEvent.DestinationReached -> {
                    log(EventType.DESTINATION, event.destinationId)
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
        container.journal.event(sid, EventType.STOP, detail = "mode_switch")
        container.journal.endSession(sid)
    }

    /** Appends to the session's event log (no-op when not recording). Never blocks the loop. */
    private fun log(type: String, stationId: Int? = null, lineId: String? = null, value: Double? = null, detail: String? = null) {
        val sid = sessionId ?: return
        val now = System.currentTimeMillis()
        container.appScope.launch {
            runCatching { container.journal.event(sid, type, stationId, lineId, value, detail, now) }
                .onFailure { Log.e(TAG, "event log failed", it) }
        }
    }

    private fun logStart(dataVersion: String?, knownCells: Int) = log(
        EventType.START,
        detail = "mode=$mode app=${BuildConfig.VERSION_NAME} data=$dataVersion known_cells=$knownCells " +
            "interval=${settings.scanIntervalSeconds}s ask=${settings.askFeedback} " +
            "battery_exempt=${Permissions.isIgnoringBatteryOptimizations(this)} " +
            "oem_confirmed=${settings.oemBackgroundConfirmed} sdk=${Build.VERSION.SDK_INT}",
    )

    /** An unanswered question expires so it does not linger to the next station. */
    private fun expireFeedback() {
        val pending = controller.state.value.pendingFeedback ?: return
        if (System.currentTimeMillis() - pending.askedAt < FEEDBACK_TIMEOUT_MS) return
        log(EventType.FEEDBACK_TIMEOUT, pending.stationId, pending.lineId)
        controller.publish { it.copy(pendingFeedback = null) }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> log(EventType.SCREEN_ON)
                Intent.ACTION_SCREEN_OFF -> log(EventType.SCREEN_OFF)
            }
        }
    }
    private var screenReceiverOn = false

    private fun registerScreenReceiver() {
        if (screenReceiverOn) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        screenReceiverOn = true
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
        if (sid != null) container.appScope.launch {
            container.journal.event(sid, EventType.STOP)
            container.journal.endSession(sid)
        }
        if (screenReceiverOn) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverOn = false
        }
        loopJob?.cancel()
        loopJob = null
        engine = null
        matcher = null
        advisor = null
        walk.stop()
        pressure.stop()
        alarm.stop()
        overlay.dismiss()
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        destinationReached = false
        lastArrival = null
        lastArrivalRode = false
        noMetroSince = 0L
        walkingLogged = false
        gotOffWarnedAt = null
        // A trip ends with the tracking; otherwise its alarm would ring again on a later ride.
        controller.clearTrip()
        controller.publish {
            it.copy(running = false, sessionId = null, alarmRinging = false, estimate = Estimate.Empty, snapshot = null,
                pendingFeedback = null, schedule = null, passedStationIds = emptyList(), notes = 0)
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
        const val ACTION_FEEDBACK = "ir.metroyab.action.FEEDBACK"
        const val EXTRA_MODE = "mode"
        const val EXTRA_STATION = "station"
        const val EXTRA_CORRECT = "correct"

        private const val MIN_GAP_MS = 500L
        private const val STALL_MIN_MS = 20_000L
        private const val FEEDBACK_TIMEOUT_MS = 3 * 60_000L
        private const val PASS_MAX_S = 120
        private const val GOT_OFF_WALK_MS = 12_000L
        private const val LEFT_METRO_MS = 20 * 60_000L
        private const val NOTE_MAX_CHARS = 1000
        private const val MAX_TRACKING_MS = 4 * 60 * 60 * 1000L
    }
}
