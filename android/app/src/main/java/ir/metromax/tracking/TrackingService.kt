package ir.metromax.tracking

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import ir.metromax.BuildConfig
import ir.metromax.MetroApp
import ir.metromax.data.journal.EventType
import ir.metromax.data.reference.ReferenceData
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.AppSettings
import ir.metromax.engine.BrtTracker
import ir.metromax.engine.CallDisruption
import ir.metromax.engine.CallGpsFallback
import ir.metromax.engine.EngineEvent
import ir.metromax.engine.Estimate
import ir.metromax.engine.TrackingEngine
import ir.metromax.engine.Trip
import ir.metromax.engine.boardingRoute
import ir.metromax.planner.boardingStop
import ir.metromax.planner.initialWalk
import ir.metromax.planner.plannedRideStops
import ir.metromax.model.GpsFix
import ir.metromax.model.Station
import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionReading
import ir.metromax.model.TransitMode
import ir.metromax.notify.ArrivalAlerts
import ir.metromax.notify.DestinationAlarm
import ir.metromax.notify.LiveNotification
import ir.metromax.notify.Notifications
import ir.metromax.notify.OverlayBanner
import ir.metromax.notify.Speaker
import ir.metromax.notify.WarningAlerts
import ir.metromax.online.UploadWorker
import ir.metromax.sensors.GpsTracker
import ir.metromax.sensors.PressureSensor
import ir.metromax.sensors.WalkReading
import ir.metromax.tracking.alarm.AlarmSession
import ir.metromax.tracking.contract.TrackingActions
import ir.metromax.tracking.contract.TrackingMode
import ir.metromax.tracking.contract.TrackingProblem
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.util.Permissions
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
 * [ir.metromax.tracking.alarm.AlarmSession] (the alarm that rings and its answers), [BrtWatch] (BRT stops, GPS dot, learning), [ScheduleWatch]
 * (train matching, ETAs), [ScreenEventLog], and the watchers of RideWatchers.kt.
 */
class TrackingService : LifecycleService(), RideHost {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }


    private val dependencies by lazy { (application as MetroApp).container.trackingServiceDependencies() }
    private val controller get() = dependencies.controller

    private lateinit var liveNotification: LiveNotification
    private lateinit var arrivals: ArrivalAlerts
    private lateinit var speaker: Speaker
    private lateinit var alarm: DestinationAlarm
    private lateinit var overlay: OverlayBanner
    private lateinit var warnings: WarningAlerts
    private lateinit var pressure: PressureSensor
    private val positioning = PositionWarning()
    private lateinit var gps: GpsPolicy
    private lateinit var rideLog: RideLog
    private lateinit var recorder: RideRecorder
    private lateinit var brt: BrtWatch
    private lateinit var schedule: ScheduleWatch
    private lateinit var screenLog: ScreenEventLog
    private val ring = AlarmSession()
    private lateinit var events: RideEvents
    private lateinit var commands: RideCommands
    private lateinit var answers: AlarmAnswers

    private var loopJob: Job? = null

    /** Metro (cells); always present while tracking. */
    private var engine: TrackingEngine? = null

    /** The BRT trip being followed by GPS alone; null on a metro trip or none. */
    private var brtRide: BrtTracker? = null

    /** A phone call on the trip (owner, Dec 2026): read from the phone state, judged by [calls]. */
    private lateinit var callWatch: CallWatch
    private val calls = CallDisruption()

    /** The GPS standing in for the stations while [calls] says a call keeps the cells from being read. */
    private var callGps: CallGpsFallback? = null

    /** A mixed way (bus and metro) followed leg by leg; null for a trip on one of them. */
    private val legs = RideLegTransitions()
    private lateinit var detector: ir.metromax.engine.detection.TransitModeDetector
    private val rerouting = AutomaticRerouting()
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
    private val wakeLock by lazy { TrackingWakeLock(this) }
    private lateinit var scans: ScanJournal
    private val leftMetro = LeftMetroWatchdog()
    private lateinit var checks: ScanChecks
    private val scanInterval = ScanIntervalKeeper()
    private val notificationGate = ChangeGate<List<Any?>>()

    override fun onCreate() {
        super.onCreate()
        liveNotification = LiveNotification(this)
        overlay = OverlayBanner(this)
        speaker = Speaker(this)
        arrivals = ArrivalAlerts(this, overlay, speaker)
        callWatch = CallWatch(this)
        alarm = DestinationAlarm(
            this,
            speaker,
            onStopped = { gaveUp -> answers.onAlarmStopped(gaveUp) })
        warnings = WarningAlerts(this)
        pressure = PressureSensor(this)
        rideLog = RideLog(
            dependencies.journal,
            dependencies.appScope,
            { settings }) { UploadWorker.uploadSoon(applicationContext) }
        scans = ScanJournal(this, dependencies.journal, rideLog, warnings)
        checks = ScanChecks(
            this,
            controller,
            rideLog,
            warnings,
            dependencies.settings,
            dependencies.appScope
        )
        brt = BrtWatch(dependencies.journal, dependencies.appScope, rideLog)
        gps = GpsPolicy(GpsTracker.shared(this), brt)
        schedule = ScheduleWatch(controller, rideLog) { brt.hopsS.toList() }
        screenLog = ScreenEventLog(this, rideLog)
        recorder = RideRecorder(
            dependencies.history,
            dependencies.appScope,
            captureClose = dependencies.rideClosed
        )
        events = RideEvents(
            this,
            controller,
            rideLog,
            ring,
            alarm,
            arrivals,
            warnings,
            brt,
            schedule,
            recorder
        )
        answers =
            AlarmAnswers(this, controller, ring, alarm, events) { stopFeature(TrackingMode.TRIP) }
        commands = RideCommands(
            this,
            controller,
            dependencies.journal,
            rideLog,
            arrivals,
            brt,
            schedule,
            events,
            gps.tracker
        )
        lifecycleScope.launch {
            dependencies.baseSettings.settings.collect { current ->
                if (!tripOn && !surveyOn && current.requiresUpdate()) shutdown()
            }
        }
    }

    /** A queued restart belongs to a newer start ID and must survive the preceding stop. */
    private var latestStartId = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        super.onStartCommand(intent, flags, startId)
        if (!tripOn && !surveyOn && dependencies.baseSettings.settings.value.requiresUpdate()) {
            shutdown()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            RunHealth.CHECK -> checkBackground(
                if (BuildConfig.DEBUG && intent.getBooleanExtra("lab", false)) RunHealth.LAB_LENGTH
                else RunHealth.LENGTH
            )
            RunHealth.CANCEL -> if (loopJob == null) {
                endCheck(false)
                stopSelf()
            }
            TrackingActions.ACTION_STOP -> {
                // With a feature: only that switch goes off; without: everything.
                val feature = intent.getStringExtra(TrackingActions.EXTRA_MODE)
                    ?.let { runCatching { TrackingMode.valueOf(it) }.getOrNull() }
                if (feature == null) shutdown() else stopFeature(feature)
            }

            TrackingActions.ACTION_STOP_ALARM -> {
                try {
                    answers.stopByUser(trackingRunning = loopJob != null)
                } finally {
                    if (::alarm.isInitialized) alarm.stop()
                }
                // Sent by a stale notification/AlarmActivity while not tracking: don't linger.
                if (loopJob == null) stopSelf()
            }

            TrackingActions.ACTION_MISSED_ANSWER -> {
                answers.answerMissed(
                    intent.getBooleanExtra(TrackingActions.EXTRA_REROUTE, false),
                    trackingRunning = loopJob != null
                )
                if (loopJob == null) stopSelf()
            }

            TrackingActions.ACTION_FEEDBACK -> {
                // Yes/No pressed on the arrival notification (works with the phone locked).
                val station = intent.getIntExtra(TrackingActions.EXTRA_STATION, -1)
                if (station >= 0) controller.feedback(
                    station,
                    intent.getBooleanExtra(TrackingActions.EXTRA_CORRECT, false)
                )
                if (loopJob == null) stopSelf()
            }

            else -> {
                val requested = intent?.getStringExtra(TrackingActions.EXTRA_MODE)
                    ?.let { runCatching { TrackingMode.valueOf(it) }.getOrNull() }
                    ?: TrackingMode.TRIP
                if (!goForeground()) return START_NOT_STICKY
                endCheck(false)
                begin(requested)
            }
        }
        // A killed tracking session is not resumed automatically: Android does not allow
        // starting a location service from the background anyway.
        return START_NOT_STICKY
    }

    private var diagnostic: Job? = null

    /** Use the real foreground notification and wake lock without opening a ride journal. */
    private fun checkBackground(length: Long) {
        if (loopJob != null || diagnostic != null || !goForeground(checking = true)) return
        wakeLock.acquire()
        RunHealth.start(this, true)
        diagnostic = lifecycleScope.launch {
            val start = SystemClock.elapsedRealtime()
            do {
                delay(RunHealth.PERIOD)
                RunHealth.beat(this@TrackingService, RunHealth.PERIOD)
            } while (SystemClock.elapsedRealtime() - start < length)
            endCheck(true)
            stopSelf()
        }
    }

    /** A real trip takes priority and must not inherit the diagnostic timer. */
    private fun endCheck(complete: Boolean) {
        val job = diagnostic ?: return
        diagnostic = null
        job.cancel()
        RunHealth.finish(this, complete)
        wakeLock.release()
    }

    private fun goForeground(checking: Boolean = false): Boolean {
        if (!Permissions.hasLocation(this)) {
            controller.publish {
                it.copy(
                    problem = TrackingProblem.NO_LOCATION_PERMISSION,
                    running = false
                )
            }
            stopSelf()
            return false
        }
        return try {
            ServiceCompat.startForeground(
                this, Notifications.ID_LIVE,
                liveNotification.build(controller.state.value, reference?.network, checking),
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
        if (BuildConfig.ADMIN_EDITION) ir.metromax.diagnostics.ResourceDiagnostics.beginRide(tripOn, surveyOn)
        if (surveyOn) gps.survey(true)
        if (loopJob?.isActive == true) {
            lifecycleScope.launch { applyFeatures() }
            return
        }
        rideLog.mode = sessionMode()
        loopJob = lifecycleScope.launch {
            // How long until the first scan and the first station (phone logs: adb logcat -s MetroTiming).
            val launchedAt = SystemClock.elapsedRealtime()
            settings = dependencies.settings.current()
            // Without the metro data nothing can be tracked: end cleanly rather than linger as a silent service.
            val ref = try {
                dependencies.reference.get()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "reference data unavailable", e)
                shutdown()
                return@launch
            }
            reference = ref
            detector = ir.metromax.engine.detection.TransitModeDetector(ref.metro, ref.brt, ref.knowledge)
            // The metro alone, exactly as before BRT existed; the BRT in an engine of its own.
            val eng = TrackingEngine(ref.metro, ref.knowledge)
            ref.brt?.let { brt.start(it) }
            schedule.start(ref)
            engine = eng
            pressure.start()
            wakeLock.acquire()
            safely("open session") { rideLog.openIfNeeded() }
            logStart(ref.dataVersion, ref.knowledge.servingCellCount)
            controller.publish {
                TrackingState(
                    running = true, trackingOn = tripOn, surveyOn = surveyOn, mode = primaryMode(),
                    sessionId = rideLog.sessionId, hasCellData = eng.hasCellData
                )
            }
            screenLog.register()

            launch { dependencies.settings.settings.collect { settings = it } }
            launch { controller.trip.collect { safely("trip") { onTripChanged(it, eng, ref) } } }
            launch {
                controller.commands.collect {
                    safely("command") {
                        commands.handle(
                            it,
                            eng
                        )
                    }
                }
            }
            Log.i(TIMING, "ready to scan after ${SystemClock.elapsedRealtime() - launchedAt} ms")
            var firstStationTold = false

            RunHealth.start(this@TrackingService, false)
            var expected = 0L
            while (isActive) {
                val started = SystemClock.elapsedRealtime()
                try {
                    scanOnce(eng)
                    RunHealth.beat(this@TrackingService, expected)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Never let one bad scan end the tracking; keep the reason for the PC.
                    ir.metromax.monitoring.Monitor.report(ir.metromax.monitoring.ErrorCategory.CELL_SCAN, e)
                    Log.e(TAG, "scan failed", e)
                    rideLog.log(EventType.ERROR, detail = e.toString().take(300))
                }
                if (!firstStationTold && controller.state.value.estimate.stationId != null) {
                    firstStationTold = true
                    Log.i(
                        TIMING,
                        "first station after ${(SystemClock.elapsedRealtime() - launchedAt) / 1000} s"
                    )
                }
                val elapsed = SystemClock.elapsedRealtime() - started
                expected = nextIntervalMs()
                delay((expected - elapsed).coerceAtLeast(MIN_GAP_MS))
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
            ir.metromax.monitoring.Monitor.report(ir.metromax.monitoring.ErrorCategory.TRIP_SERVICE, e)
            Log.e(TAG, "$what failed", e)
            rideLog.log(EventType.ERROR, detail = "$what: " + e.toString().take(250))
        }
    }

    /** The trip was set or cleared (by the user, or by the end of it): the engine follows. */
    private fun onTripChanged(trip: Trip?, eng: TrackingEngine, ref: ReferenceData) {
        gps.resetTrip()
        positioning.reset()
        // A new trip (or another city): the GPS stand-in of a call starts afresh, on the current network.
        callGps = null
        if (trip == null) {
            rerouting.reset()
            if (currentEstimate()?.trip != null) rideLog.log(EventType.TRIP_CLEARED)
            eng.clearTrip()
            brtRide = null
            legs.reset()
            ring.reset()
        } else {
            // A new trip (also "plan again"): stop any old alarm, and the wrong-way mute is lifted.
            if (alarm.isRinging) alarm.stop()
            ring.reset()
            rideLog.log(
                EventType.TRIP_SET,
                trip.destinationId,
                detail = "origin=${trip.originId} alarm=${trip.alarmStopsBefore}"
            )
            if (trip.originId?.let(eng::keepsPositionAgainst) == true) {
                val here = eng.currentEstimate()
                rideLog.log(
                    EventType.ORIGIN_IGNORED,
                    trip.originId,
                    detail = "at=${here.stationId} p=${here.probability}"
                )
            }
            // A mixed way: leg by leg, each by its own tracker. Else a BRT destination is followed by GPS alone,
            // anything else by the metro's engine.
            val first = legs.reset(trip)
            if (first != null) {
                startLeg(first, eng, ref)
            } else {
                val bus = ref.brt?.takeIf { it.stationById.containsKey(trip.destinationId) }
                startTracker(trip, eng, bus)
            }
            val guide = (application as MetroApp).container.session.tripSession.guidedWay.value
            val progress = currentEstimate()?.trip
            val origin = trip.originId ?: progress?.plan?.firstOrNull()?.stationId ?: guide?.boardingStop()
            if (origin != null && (progress == null || progress.plan.isEmpty() || progress.plan.first().stationId == origin) &&
                controller.takeGuide(trip)
            ) {
                val terminal = progress?.boardingRoute(ref.network)?.stopIds?.lastOrNull()
                arrivals.startGuide(ref.network, origin, terminal, settings, guide?.initialWalk(origin))
            }
        }
        publishTripTracker()
    }

    /** Starts a leg with its own tracker while keeping the parent trip and alarm state. */
    private fun startLeg(
        start: RideLegTransitions.LegStart,
        eng: TrackingEngine,
        ref: ReferenceData,
        transferFrom: Station? = null
    ) {
        val trip = start.trip
        val mode = start.leg.mode
        val bus = ref.brt?.takeIf { mode == TransitMode.BRT }
        rideLog.log(
            EventType.TRIP_SET, trip.destinationId,
            detail = "origin=${trip.originId} leg=${start.number}/${start.total} mode=$mode"
        )
        startTracker(trip, eng, bus, start.leg.stationIds, transferFrom)
        publishTripTracker()
    }

    /** Applies the selected tracker to both single-mode trips and mixed legs. */
    private fun startTracker(
        trip: Trip, eng: TrackingEngine, bus: MetroNetwork?, plannedStops: List<Int> = emptyList(),
        transferFrom: Station? = null,
    ) {
        if (bus != null) {
            eng.clearTrip()
            val guide = (application as MetroApp).container.session.tripSession.guidedWay.value
            val stops = plannedStops.ifEmpty { guide?.plannedRideStops().orEmpty() }
            val board = trip.originId ?: stops.firstOrNull() ?: guide?.boardingStop()
            brtRide = BrtTracker(
                bus,
                brt.gps?.positions().orEmpty(),
                plannedStops = stops
            ).also {
                it.startTrip(
                    trip,
                    transferFrom,
                    transferFrom == null && guide?.initialWalk(board) != null
                )
            }
        } else {
            brtRide = null
            events.handle(eng.startTrip(trip))
        }
    }

    /** Updates the displayed mode once the tracker and its estimated position are ready. */
    private fun publishTripTracker() {
        val transit = if (brtRide != null) TransitMode.BRT else TransitMode.METRO
        controller.publish { it.copy(estimate = currentEstimate() ?: it.estimate, transit = transit, mixedRoute = legs.route) }
        refreshNotification()
    }

    override val onMiddleLeg: Boolean get() = legs.onMiddleLeg

    override val quietForCall: Boolean get() = calls.quiet(System.currentTimeMillis())

    override fun legEnded(destinationId: Int): Boolean {
        val arrival = legs.arrived(destinationId, controller.trip.value?.destinationId)
        val next = arrival.next ?: return arrival.handled
        val ref = reference ?: return true
        val eng = engine ?: return true
        ringAndStartLeg(next, eng, ref)
        return true
    }

    /** Change notice with the alarm sound, then the next leg's tracker (same as a formal leg end). */
    private fun ringAndStartLeg(
        next: RideLegTransitions.LegStart,
        eng: TrackingEngine,
        ref: ReferenceData,
    ) {
        val from = next.transferFromId ?: next.leg.fromId
        events.ringLegTransfer(ref.network, from, next.leg, next.finalDestination)
        val platform = next.transferFromId?.let { ref.network.stationById[it] ?: ref.brt?.stationById?.get(it) }
        startLeg(next, eng, ref, platform)
    }

    /** The GPS stands in for the stations: a trip on the metro (not a bus leg), in a call that keeps the cells away. */
    private fun callFallbackOn(ride: BrtTracker?): Boolean =
        tripOn && ride == null && calls.disrupted

    /**
     * While [callFallbackOn]: the station ahead the fix is at, announced as the engine's own arrival. Once the call no
     * longer disturbs, it is forgotten and the cells (and the usual ground-level rules) decide again.
     */
    private fun placeByGpsInCall(eng: TrackingEngine, ride: BrtTracker?, fix: GpsFix?, now: Long) {
        if (!callFallbackOn(ride)) {
            callGps?.reset()
            return
        }
        val metro = reference?.metro ?: return
        val fallback = callGps ?: CallGpsFallback(metro).also { callGps = it }
        val station = fallback.stationFor(eng.currentEstimate().trip, fix, now) ?: return
        rideLog.log(
            EventType.PRE_ALARM,
            station,
            value = fix?.accuracyM?.toDouble(),
            detail = "call_gps"
        )
        events.handle(eng.confirmByGps(station))
    }

    private suspend fun scanOnce(eng: TrackingEngine) {
        checks.stall()
        val locationOn = scans.locationOn()
        val snapshot = dependencies.scanner.scan()
        scans.noteCells(snapshot)
        // A call that took every SIM off 4G: the person is told once to watch the stations themselves.
        if (calls.onScan(callWatch.inCall(), snapshot, snapshot.timeMillis).warn && tripOn) {
            rideLog.log(
                EventType.PRE_ALARM,
                currentEstimate()?.stationId,
                detail = "call_disrupted"
            )
            arrivals.onCallDisrupted()
        }
        // The receiver's fix, unless it is jammed.
        val fix = gps.read()
        val raw = gps.sample
        val now = snapshot.timeMillis
        val brtStop = brt.nearStop(fix, now)
        val active = controller.trip.value
        val pressureHpa = pressure.latestHpa
        val decision = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            detector.observe(snapshot, raw, fix, brtStop?.first, pressureHpa)
        }
        if (active != null && decision.mode == TransitMode.BRT) gps.observeRoad(now)
        // Independent evidence can open a metro station outside the planned transfer.
        val ride = brtRide
        val update = eng.onScan(
            snapshot,
            surfaceFix = fix,
            cellStations = if (ride == null) null else if (decision.confirmed && decision.mode == TransitMode.METRO)
                setOfNotNull(decision.station) else emptySet(),
        )
        val rideUpdate = ride?.onFix(fix, now)
        fun preAlarmFor(events: List<EngineEvent>, id: Int) = !onMiddleLeg &&
            events.any { it is EngineEvent.PreAlarm && it.destinationId == id }
        rideUpdate?.nearStop?.takeUnless { preAlarmFor(rideUpdate.events, it) }?.let { id ->
            reference?.brt?.let { network ->
                arrivals.onNear(
                    network, id, settings, SurfaceWatch.getsOffAt(rideUpdate.estimate, id),
                    destination = ir.metromax.notify.NearNotice.finalStop(onMiddleLeg, rideUpdate.estimate.trip?.trip?.destinationId, id),
                )
            }
        }
        if (update.estimate.knownServing > 0) brt.metroHeardAt = now
        gps.afterScan(
            reference?.metro,
            update.estimate,
            now,
            tripOn,
            surveyOn,
            brtRide = ride != null,
            callFallback = callFallbackOn(ride)
        )?.takeUnless { preAlarmFor(update.events, it) }?.let { id ->
            reference?.metro?.let {
                arrivals.onNear(
                    it,
                    id,
                    settings,
                    getOff = SurfaceWatch.getsOffAt(update.estimate, id),
                    destination = ir.metromax.notify.NearNotice.finalStop(onMiddleLeg, update.estimate.trip?.trip?.destinationId, id),
                )
            }
        }
        val steps = WalkReading.None
        // Recorded per scan: the radio's standing/moving (the train), nothing from step sensors.
        val reading = MotionReading(update.estimate.motion, null, 0L)
        checks.expireFeedback()
        val problem = positioning.resolve(scans.problem(locationOn, snapshot), ride != null,
            decision.quality, now)
        // RideLog opens recording sessions only for the admin edition.
        val recorded = scans.record(
            snapshot,
            reading, pressureHpa, rideUpdate?.estimate ?: update.estimate, raw,
            decision, ride != null || surveyOnBrtLine, problem,
        )
        if (controller.trip.value !== active || !controller.state.value.running) return
        val ref = reference
        if (active != null && tripOn && !alarm.isRinging && ref != null &&
            rerouting.correct(active, decision, ride != null, legs.route, ref,
                dependencies.tripSession.get(), controller, now)
        ) {
            val station = decision.station ?: return
            if (decision.mode == TransitMode.METRO) eng.confirmDetected(station)
            controller.publish {
                it.copy(detection = decision, recordedScans = it.recordedScans + if (recorded) 1 else 0)
            }
            rideLog.log(EventType.TRANSIT_MODE, station, detail = "rerouted=${decision.mode}")
            arrivals.onCorrection(ref.network, station, settings)
            return
        }
        if (controller.trip.value !== active || !controller.state.value.running) return
        val busLeg = if (ride == null && ref?.brt != null && decision.mode == TransitMode.BRT && decision.confirmed) {
            legs.confirmedBus(brtStop?.first)
        } else null
        if (busLeg != null && ref != null) {
            ringAndStartLeg(busLeg, eng, ref)
        } else if (ride != null && decision.confirmed && decision.mode == TransitMode.METRO &&
            decision.station != null && legs.onNextLeg(decision.station)) {
            val arrivalsHere = eng.confirmDetected(decision.station).ifEmpty {
                update.events.filterIsInstance<EngineEvent.Arrived>().filter { it.stationId == decision.station }
            }
            val next = legs.confirmedMetro(decision.station)
            if (next != null && ref != null) {
                ringAndStartLeg(next, eng, ref)
                events.handle(arrivalsHere)
            }
        } else events.handle(rideUpdate?.events ?: update.events)
        // In a call that keeps the cells from being read: a station ahead within 400 m of the fix is announced.
        placeByGpsInCall(eng, brtRide, fix, now)
        events.tick(now)
        if (ride == null) {
            checks.walking(update.estimate, steps)
            // Still on the way: a known metro cell, or the GPS at a BRT stop.
            if (checkLeftMetro(update.estimate.knownServing + if (brtStop != null) 1 else 0)) return
        }
        // One state update per scan (every update compares and re-emits the whole state).
        val estimate = currentEstimate() ?: return
        val transit = if (brtRide != null) TransitMode.BRT else TransitMode.METRO
        val info = schedule.info(estimate)
        controller.publish {
            it.withScan(
                estimate, snapshot, reading, steps, pressureHpa, problem,
                info, recorded, transit, gps.isOn, gps.latest, brtStop.takeUnless { brtRide?.awaitingBus == true },
            ).copy(detection = decision)
        }
        refreshNotification()
        if (BuildConfig.ADMIN_EDITION) {
            ir.metromax.diagnostics.ResourceDiagnostics.onTracking(
                trip = tripOn,
                survey = surveyOn,
                logging = rideLog.sessionId != null,
                rideVehicle = if (brtRide != null) "brt" else "metro",
                underground = gps.undergroundHeld,
                wake = wakeLock.held,
            )
        }
    }

    /** The wait between two scans: the user's interval, longer while the metro is silent (see [ScanPacer]). */
    private fun nextIntervalMs(): Long =
        // A BRT trip is followed at the full pace: out of the metro's reach is where it lives.
        if (brtRide != null || surveyOn) settings.scanIntervalSeconds * 1000L else scanInterval.next(
            settings.scanIntervalSeconds * 1000L,
            leftMetro.silentMs(SystemClock.elapsedRealtime())
        ) { seconds ->
            rideLog.log(EventType.SCAN_PACE, value = seconds)
        }

    // ---- engines

    override fun activeEngine(): TrackingEngine? = engine

    override fun currentEstimate(): Estimate? =
        brtRide?.currentEstimate() ?: engine?.currentEstimate()

    override fun engineOf(stationId: Int): TrackingEngine? =
        engine.takeIf { reference?.brt?.stationById?.containsKey(stationId) != true }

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
            if (surveyOn) gps.survey(true)
            if (loopJob?.isActive != true) {
                rideLog.closeForModeSwitch()
                return
            }
            controller.publish {
                it.copy(
                    sessionId = rideLog.sessionId,
                    recordedScans = 0,
                    marks = 0
                )
            }
        }
        controller.publish {
            it.copy(
                trackingOn = tripOn,
                surveyOn = surveyOn,
                mode = primaryMode()
            )
        }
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
                brtRide = null
                events.reset(); leftMetro.reset(); checks.reset(); recorder.end()
                gps.stop()
            }

            TrackingMode.SURVEY -> {
                surveyOn = false; surveyOnBrtLine = false
                gps.survey(false)
            }
        }
        if (!tripOn && !surveyOn) {
            shutdown(); return
        }
        notificationGate.reset()
        lifecycleScope.launch { applyFeatures() }
    }

    private fun logStart(dataVersion: String?, knownCells: Int) = rideLog.log(
        EventType.START,
        detail = startLogDetail(
            rideLog.mode,
            BuildConfig.VERSION_NAME,
            dataVersion,
            knownCells,
            settings.scanIntervalSeconds,
            settings.askFeedback,
            Permissions.isIgnoringBatteryOptimizations(this),
            settings.oemBackgroundConfirmed,
            Build.VERSION.SDK_INT,
        ),
    )

    /** Re-posts the live notification when what it shows changed. */
    @SuppressLint("MissingPermission")
    override fun refreshNotification() {
        if (loopJob == null) return
        val state = controller.state.value
        if (!notificationGate.changed(liveNotification.contentKey(state))) return
        NotificationManagerCompat.from(this)
            .notify(Notifications.ID_LIVE, liveNotification.build(state, reference?.network))
    }

    private fun shutdown() {
        if (diagnostic != null) {
            endCheck(false)
            stopSelf()
            return
        }
        RunHealth.finish(this, true)
        rideLog.end()
        recorder.end()
        // The ride may have earned a new rank: said right away, not only when the champions screen is opened.
        dependencies.appScope.launch { runCatching { delay(2_000); dependencies.checkRank() } }
        screenLog.unregister()
        loopJob?.cancel()
        loopJob = null
        engine = null
        brtRide = null
        calls.reset()
        callGps = null
        gps.survey(false)
        gps.stop()
        if (BuildConfig.ADMIN_EDITION) ir.metromax.diagnostics.ResourceDiagnostics.endRide()
        rerouting.reset()
        brt.reset()
        tripOn = false; surveyOn = false; surveyOnBrtLine = false
        schedule.reset()
        pressure.stop()
        alarm.stop()
        overlay.dismiss()
        wakeLock.release()
        ring.reset()
        events.reset()
        leftMetro.reset()
        scanInterval.reset()
        checks.reset()
        notificationGate.reset()
        // A trip ends with the tracking; otherwise its alarm would ring again on a later ride.
        controller.clearTrip()
        // Finish the old foreground request before observers can react to the stopped state.
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(latestStartId)
        controller.publish {
            it.copy(running = false, sessionId = null, alarmRinging = false, overshoot = emptyList(), missed = null, estimate = Estimate.Empty, snapshot = null,
                pendingFeedback = null, schedule = null, passedStationIds = emptyList(), notes = 0,
                mixedRoute = null, transit = TransitMode.METRO, gpsOn = false, gps = null, trackingOn = false, surveyOn = false,
                brtStopId = null, brtStopDistanceM = null)
        }
    }

    override fun onDestroy() {
        endCheck(false)
        RunHealth.finish(this, false)
        if (loopJob != null || rideLog.sessionId != null) shutdown()
        if (::alarm.isInitialized) alarm.stop()
        gps.release()
        speaker.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TrackingService"
        private const val TIMING = "MetroTiming"
        private const val MIN_GAP_MS = 500L
    }
}
