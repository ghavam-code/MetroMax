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
import ir.metroyab.notify.Speaker
import ir.metroyab.notify.Notifications
import ir.metroyab.notify.OverlayBanner
import ir.metroyab.notify.WarningAlerts
import ir.metroyab.schedule.ScheduleAdvisor
import ir.metroyab.schedule.TehranClock
import ir.metroyab.schedule.TrainMatcher
import ir.metroyab.sensors.PressureSensor
import ir.metroyab.sensors.StepSource
import ir.metroyab.sensors.WalkReading
import ir.metroyab.model.MotionReading
import ir.metroyab.model.MotionState
import ir.metroyab.util.Permissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import ir.metroyab.engine.CellKnowledge
import ir.metroyab.engine.EngineConfig
import ir.metroyab.engine.GpsPositioning
import ir.metroyab.model.GpsFix
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.ServingKey
import ir.metroyab.model.TransitMode
import ir.metroyab.sensors.GpsTracker
import kotlinx.coroutines.withContext
import ir.metroyab.schedule.ScheduleInfo
import ir.metroyab.schedule.BrtRide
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
    private lateinit var speaker: Speaker
    /** The station whose line-change alert already rang (once per pass). */
    private var transferRungAt: Int? = null
    private lateinit var alarm: DestinationAlarm
    private lateinit var overlay: OverlayBanner
    private lateinit var warnings: WarningAlerts
    private lateinit var pressure: PressureSensor
    private lateinit var gpsTracker: GpsTracker

    private var loopJob: Job? = null
    /** Metro (cells); always present while tracking. */
    private var engine: TrackingEngine? = null
    /** BRT (GPS first, cells as fallback); null when the data has no BRT line. */
    private var brtEngine: TrackingEngine? = null
    private var brtGps: GpsPositioning? = null
    private val arbiter = ModeArbiter()
    private val learner = StationLearner()
    /** Cells learned at BRT stations (cell -> station -> samples), mirrored from the journal. */
    private val learned = HashMap<ServingKey, MutableMap<Int, Int>>()
    /** When a known metro cell was last heard (the receiver sleeps meanwhile). */
    private var metroHeardAt = 0L
    /** BRT hop durations measured on this ride (s), and the last BRT arrival (station, time). */
    private val brtHopsS = ArrayDeque<Int>()
    private var lastBrtArrival: Pair<Int, Long>? = null
    private var matcher: TrainMatcher? = null
    private var advisor: ScheduleAdvisor? = null
    private var reference: ReferenceData? = null
    private var settings = AppSettings()
    /** The journal session's mode: a survey while data is collected, else a trip. */
    private var mode = TrackingMode.TRIP
    /** The two independent switches: station tracking and data collection. */
    private var tripOn = false
    private var surveyOn = false
    /** Data is being collected on a bus line: the satellite receiver helps place the marks. */
    private var surveyBrt = false
    private var sessionId: String? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var destinationReached = false
    private var locationWasOn = true
    private var hadCells = true
    private val passes = PassDetector()
    private val leftMetro = LeftMetroWatchdog()
    private val walking = WalkWatcher()
    private val stalls = StallWatch()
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
        alarm = DestinationAlarm(this, speaker, onStopped = ::onAlarmStopped)
        warnings = WarningAlerts(this)
        pressure = PressureSensor(this)
        gpsTracker = GpsTracker(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                // With a feature: only that switch goes off; without: everything.
                val feature = intent.getStringExtra(EXTRA_MODE)?.let { runCatching { TrackingMode.valueOf(it) }.getOrNull() }
                if (feature == null) shutdown() else stopFeature(feature)
            }
            ACTION_STOP_ALARM -> {
                // Confirming the destination alarm ends the tracking too; a line-change alert does not.
                val atDestination = destinationReached
                alarm.stop()
                if (atDestination && loopJob != null && tripOn) stopFeature(TrackingMode.TRIP)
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

    private fun sessionMode() = if (surveyOn) TrackingMode.SURVEY else TrackingMode.TRIP
    private fun primaryMode() = if (tripOn) TrackingMode.TRIP else TrackingMode.SURVEY

    private fun begin(requested: TrackingMode) {
        when (requested) {
            TrackingMode.TRIP -> tripOn = true
            TrackingMode.SURVEY -> surveyOn = true
        }
        if (loopJob?.isActive == true) {
            lifecycleScope.launch { applyFeatures() }
            return
        }
        mode = sessionMode()
        loopJob = lifecycleScope.launch {
            settings = container.settings.current()
            val ref = container.reference.get()
            reference = ref
            // The metro alone, exactly as before BRT existed; the BRT in an engine of its own.
            val eng = TrackingEngine(ref.metro, ref.knowledge)
            ref.brt?.let { brt -> startBrt(ref, brt) }
            if (!ref.timetable.isEmpty) matcher = TrainMatcher(ref.network, ref.timetable)
            // ETAs: the metro's timetable, the BRT's average hop times and headways.
            if (!ref.timetable.isEmpty || ref.lineTimes.isNotEmpty()) {
                advisor = ScheduleAdvisor(ref.network, ref.timetable, lineTimes = ref.lineTimes)
            }
            engine = eng
            pressure.start()
            acquireWakeLock()
            openSessionIfNeeded()
            logStart(ref.dataVersion, ref.knowledge.servingCellCount)
            controller.publish {
                TrackingState(running = true, trackingOn = tripOn, surveyOn = surveyOn, mode = primaryMode(),
                    sessionId = sessionId, hasCellData = eng.hasCellData)
            }
            registerScreenReceiver()

            launch { container.settings.settings.collect { settings = it } }
            launch {
                controller.trip.collect { trip ->
                    if (trip == null) {
                        if (active().currentEstimate().trip != null) log(EventType.TRIP_CLEARED)
                        eng.clearTrip()
                        brtEngine?.clearTrip()
                    } else {
                        log(EventType.TRIP_SET, trip.destinationId, detail = "origin=${trip.originId} alarm=${trip.alarmStopsBefore}")
                        if (trip.originId?.let(eng::keepsPositionAgainst) == true) {
                            val here = eng.currentEstimate()
                            log(EventType.ORIGIN_IGNORED, trip.originId, detail = "at=${here.stationId} p=${here.probability}")
                        }
                        // The trip runs in the engine of its destination (metro + BRT trips: later).
                        val brt = brtEngine
                        val (target, other) = if (brt != null && ref.brt?.stationById?.containsKey(trip.destinationId) == true)
                            brt to eng else eng to brt
                        other?.clearTrip()
                        handleEvents(target.startTrip(trip))
                    }
                    controller.publish { it.copy(estimate = active().currentEstimate()) }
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
                delay((nextIntervalMs() - elapsed).coerceAtLeast(MIN_GAP_MS))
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
        val fix = gpsTracker.latest?.takeIf { gpsTracker.isOn }
        // Tracking is for the metro only. The GPS does not place the user on a bus line: it gives the
        // map a separate pulsing dot on the nearest BRT stop within BRT_SNAP_M.
        val update = eng.onScan(snapshot)
        val now = snapshot.timeMillis
        if (update.estimate.knownServing > 0) metroHeardAt = now
        val brtStop = nearBrtStop(fix, now)
        val transit = TransitMode.METRO
        gpsTracker.setWanted(gpsWanted(now))
        learnAtBrtStation(fix, snapshot, now)
        val steps = WalkReading.None
        // Recorded per scan: the radio's standing/moving (the train), nothing from step sensors.
        val reading = MotionReading(update.estimate.motion, null, 0L)
        expireFeedback()
        val recorded = sessionId?.let { sid ->
            runCatching { container.journal.record(sid, snapshot, reading, pressure.latestHpa, update.estimate, fix) }
                .onFailure { Log.e(TAG, "journal write failed", it) }
                .isSuccess
        } ?: false
        val problem = when {
            !Permissions.hasLocation(this) -> TrackingProblem.NO_LOCATION_PERMISSION
            !locationOn -> TrackingProblem.LOCATION_OFF
            snapshot.cells.isEmpty() -> TrackingProblem.NO_CELLS
            else -> null
        }
        handleEvents(update.events)
        checkWalking(update.estimate, steps)
        // Still on the way: a known metro cell, or the GPS at a BRT stop.
        if (checkLeftMetro(update.estimate.knownServing + if (brtStop != null) 1 else 0)) return
        // One state update per scan (every update compares and re-emits the whole state).
        val estimate = active().currentEstimate()
        val schedule = scheduleNow(estimate)
        controller.publish {
            it.copy(
                estimate = estimate, snapshot = snapshot, motion = reading, walk = steps,
                pressureHpa = pressure.latestHpa, problem = problem,
                schedule = schedule ?: it.schedule.takeIf { transit == TransitMode.METRO },
                recordedScans = it.recordedScans + if (recorded) 1 else 0,
                transit = transit, gpsOn = gpsTracker.isOn, gps = gpsTracker.latest,
                brtStopId = brtStop?.first, brtStopDistanceM = brtStop?.second,
            )
        }
        refreshNotification()
    }

    /** The BRT stop the fix is within [BRT_SNAP_M] m of, and the distance: the pulsing dot of the map. */
    private fun nearBrtStop(fix: GpsFix?, now: Long): Pair<Int, Int>? {
        val gps = brtGps ?: return null
        if (fix == null || now - fix.timeMillis > FIX_MAX_AGE_MS || fix.accuracyM > SNAP_MAX_ACCURACY_M) return null
        val (id, d) = gps.nearest(fix) ?: return null
        return if (d <= ir.metroyab.tracking.BRT_SNAP_M) id to d.toInt() else null
    }

    /** Times one BRT hop (previous station -> [stationId]) for this ride's ETA. */
    private fun measureBrtHop(stationId: Int) {
        val now = System.currentTimeMillis()
        val last = lastBrtArrival
        lastBrtArrival = stationId to now
        if (last == null || last.first == stationId) return
        val s = ((now - last.second) / 1000).toInt()
        // A plausible hop only: not a wait at the first stop, nor a stop the GPS missed.
        if (s !in BRT_HOP_MIN_S..BRT_HOP_MAX_S) return
        brtHopsS.addLast(s)
        while (brtHopsS.size > BRT_HOPS_KEPT) brtHopsS.removeFirst()
    }

    /**
     * The satellite receiver, while tracking and out of the metro's reach (no known cell for 20 s;
     * in bursts of 10 s a minute once that has lasted a few minutes), so the map's pulsing dot can
     * find a BRT stop; while collecting data on a bus line it follows the line.
     */
    private fun gpsWanted(now: Long): Boolean {
        if (brtGps == null) return false
        if (surveyOn && surveyBrt) return true
        if (!tripOn) return false
        val silent = now - metroHeardAt
        return when {
            silent < GPS_AFTER_METRO_SILENT_MS -> false
            silent < GPS_BURSTS_AFTER_MS -> true
            else -> (now / 1000) % GPS_BURST_PERIOD_S < GPS_BURST_ON_S
        }
    }

    /** The engine whose mode is active (BRT only while the arbiter says so). */
    private fun activeOrNull(): TrackingEngine? =
        if (controller.state.value.transit == TransitMode.BRT) brtEngine ?: engine else engine

    private fun active(): TrackingEngine = checkNotNull(activeOrNull()) { "not tracking" }

    /** The engine whose network has [stationId] (metro or BRT). */
    private fun engineOf(stationId: Int): TrackingEngine? =
        if (reference?.brt?.stationById?.containsKey(stationId) == true) brtEngine else engine

    /** Builds the BRT engine: station positions from the data plus those learned here, cells likewise. */
    private suspend fun startBrt(ref: ReferenceData, brt: MetroNetwork) {
        val learnedPositions = runCatching { container.journal.learnedStations() }.getOrDefault(emptyMap())
        val positions = brt.stations.mapNotNull { s ->
            // The data's position wins; a learned one fills stations the data does not place.
            (if (s.lat != null && s.lon != null) s.lat to s.lon else learnedPositions[s.id])?.let { s.id to it }
        }.toMap()
        runCatching { container.journal.learnedCells() }.getOrDefault(emptyMap())
            .forEach { (key, byStation) -> learned[key] = byStation.toMutableMap() }
        val gps = GpsPositioning(positions)
        brtGps = gps
        // The BRT is not tracked: only its stops' positions are kept (for the map's GPS dot and for
        // learning which cells are heard at each stop - stored in learned_cell, not used yet).
        log(EventType.BRT_READY, detail = "stations=${brt.stations.size} located=${positions.size} learned_cells=${learned.size}")
    }

    /** Standing at a BRT station with a precise fix: the cells heard are that station's (see [StationLearner]). */
    private fun learnAtBrtStation(fix: GpsFix?, snapshot: RadioSnapshot, now: Long) {
        val gps = brtGps ?: return
        val (station, cells) = learner.observe(gps, fix, snapshot, now) ?: return
        cells.forEach { key -> learned.getOrPut(key) { HashMap() }.merge(station, 1, Int::plus) }
        container.appScope.launch {
            runCatching { container.journal.learnCells(station, cells, now) }.onFailure { Log.e(TAG, "learning failed", it) }
        }
    }

    /** The user marked a BRT station: its position from a precise fix (stations the data lacks get placed). */
    private fun learnStationPosition(stationId: Int) {
        val brt = reference?.brt ?: return
        if (!brt.stationById.containsKey(stationId)) return
        val fix = gpsTracker.latest?.takeIf { it.accuracyM <= MARK_FIX_ACCURACY_M && System.currentTimeMillis() - it.timeMillis <= 10_000 } ?: return
        container.appScope.launch { runCatching { container.journal.learnStation(stationId, fix) } }
        val station = brt.stationById[stationId] ?: return
        if (station.lat == null || station.lon == null) {
            brtGps?.let { gps -> gps.updateStations(gps.positions() + (stationId to (fix.lat to fix.lon))) }
        }
        log(EventType.BRT_STATION_FIX, stationId, value = fix.accuracyM.toDouble(), detail = "lat=${fix.lat} lon=${fix.lon}")
    }

    /** The wait between two scans: the user's interval, longer while the metro is silent (see [ScanPacer]). */
    private fun nextIntervalMs(): Long {
        val base = settings.scanIntervalSeconds * 1000L
        val interval = pacer.intervalMs(base, leftMetro.silentMs(System.currentTimeMillis()))
        if (interval != pacedMs) {
            if (pacedMs != 0L) log(EventType.SCAN_PACE, value = interval / 1000.0)
            pacedMs = interval
        }
        return interval
    }

    /** Recomputes the timetable view (train, ETAs, departures) for this moment and publishes it. */
    private suspend fun updateSchedule() {
        val estimate = activeOrNull()?.currentEstimate() ?: return
        val info = scheduleNow(estimate) ?: return
        controller.publish { it.copy(schedule = info) }
    }

    /** The timetable view for [estimate], computed off the main thread (null without a timetable). */
    private suspend fun scheduleNow(estimate: Estimate): ScheduleInfo? {
        val adv = advisor ?: return null
        val now = System.currentTimeMillis()
        val nowS = TehranClock.secondOfDay(now)
        // The matched train only while we can still be on it: not once the platform tells another
        // line (walking to a transfer, Mahdiyeh Nov 2026) or at a station it does not serve.
        val onBrt = controller.state.value.transit == TransitMode.BRT
        val match = matcher?.currentMatch(nowS)?.takeIf { m ->
            !onBrt && (estimate.lineId == null || estimate.lineId == m.train.lineId) &&
                (estimate.stationId == null || m.train.pattern.serves(estimate.stationId))
        }
        // On the BRT: on board once the bus left a station on this ride, else waiting at the stop.
        val ride = if (!onBrt) null else BrtRide(
            onBoard = estimate.previousStationId != null,
            measuredHopsS = brtHopsS.toList(),
            sinceDepartS = estimate.departedAtMillis.takeIf { it > 0 }?.let { ((now - it) / 1000).toInt() } ?: 0,
        )
        return withContext(Dispatchers.Default) {
            runCatching { adv.info(estimate.trip?.plan, estimate.stationId, match, nowS, TehranClock.dayType(now), ride) }
                .onFailure { Log.e(TAG, "schedule failed", it) }.getOrNull()
        }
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

    /** Logs and shows a station the train ran through (see [PassDetector]). */
    private fun detectPassed(stationId: Int, previousStopped: Boolean?, estimate: Estimate?) {
        val passed = passes.onArrival(stationId, previousStopped, estimate?.previousStationId, System.currentTimeMillis()) ?: return
        val prev = passed.stationId
        val scheduledS = estimate?.travelRouteId?.let { route -> reference?.timetable?.runTimeS(route, prev, stationId) }
        log(EventType.PASSED, prev, estimate?.lineId, passed.tookS.toDouble(), "next=$stationId scheduled=$scheduledS")
        controller.publish { it.copy(passedStationIds = (it.passedStationIds - prev) + prev) }
    }

    /** Walking at a station: logged, and a warning on getting off early (see [WalkWatcher]). */
    private fun checkWalking(estimate: Estimate, steps: WalkReading) {
        val verdict = walking.onScan(estimate, steps, reference?.network, SystemClock.elapsedRealtime())
        verdict.walkingChanged?.let { started ->
            log(if (started) EventType.WALK_START else EventType.WALK_STOP, estimate.stationId, estimate.lineId,
                steps.cadence.toDouble(), "source=${steps.source}")
        }
        val here = verdict.gotOffEarlyAt?.takeIf { tripOn } ?: return
        val trip = estimate.trip ?: return
        val network = reference?.network ?: return
        log(EventType.GOT_OFF_EARLY, here, estimate.lineId, detail = "destination=${trip.trip.destinationId} left=${trip.stopsLeft}")
        warnings.gotOffEarly(network, here, trip.trip.destinationId, trip.stopsLeft)
    }

    /**
     * Stops tracking with a notification once the user has left the metro (see
     * [LeftMetroWatchdog]), so the battery is not drained. Trip mode only: a survey may be on
     * unmapped lines on purpose. True when stopped.
     */
    private fun checkLeftMetro(heard: Int): Boolean {
        if (!tripOn || surveyOn || reference?.knowledge?.isEmpty != false) return false
        if (!leftMetro.onScan(heard, System.currentTimeMillis())) return false
        log(EventType.AUTO_STOP, detail = "no_metro_cells_${leftMetro.limitMs / 60_000}min")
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

    /** Android froze the app (see [StallWatch]): logged, warned once per session. */
    private fun checkStall() {
        val stall = stalls.onScan(SystemClock.elapsedRealtime(), settings.scanIntervalSeconds * 1000L) ?: return
        Log.w(TAG, "scan loop stalled for ${stall.gapMs / 1000} s")
        log(EventType.STALL, value = stall.gapMs / 1000.0)
        controller.publish { it.copy(stalls = it.stalls + 1) }
        // Frozen despite the user's "done": that setting evidently did not take effect.
        if (settings.oemBackgroundConfirmed) {
            container.appScope.launch { container.settings.update { it.copy(oemBackgroundConfirmed = false) } }
        }
        if (stall.firstInSession) warnings.scanStalled(stall.gapMs / 1000)
    }

    private suspend fun handle(command: TrackingCommand, metro: TrackingEngine) {
        // A command about a station goes to the engine (metro / BRT) that knows it.
        val station = when (command) {
            is TrackingCommand.Feedback -> command.stationId
            is TrackingCommand.Mark -> command.stationId
            else -> null
        }
        val eng = station?.let(::engineOf) ?: activeOrNull() ?: metro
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
                    handleEvents((engineOf(real) ?: eng).confirmStation(real))
                }
                controller.publish { it.copy(pendingFeedback = null, estimate = active().currentEstimate()) }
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
            is TrackingCommand.SurveyLine -> {
                surveyBrt = command.lineId?.let { reference?.network?.lineById?.get(it)?.mode } == TransitMode.BRT
            }
            is TrackingCommand.Mark -> {
                sessionId?.let { container.journal.mark(it, command.stationId, command.kind, command.lineId) }
                if (command.kind != MarkKind.CONFIRM_NO) learnStationPosition(command.stationId)
                if (command.kind == MarkKind.CONFIRM_NO) eng.rejectStation(command.stationId)
                else handleEvents(eng.confirmStation(command.stationId))
                controller.publish {
                    it.copy(
                        estimate = active().currentEstimate(),
                        marks = it.marks + 1,
                        lastMarkStationId = command.stationId,
                    )
                }
                refreshNotification()
            }
        }
    }

    private fun handleEvents(events: List<EngineEvent>) {
        // Announcements, alarms and the pass detector belong to tracking: data collection alone is silent.
        if (!tripOn) return
        val network = reference?.network ?: return
        for (event in events) {
            when (event) {
                // Stations under construction are only shown in the live notification.
                is EngineEvent.Arrived -> {
                    val estimate = activeOrNull()?.currentEstimate()
                    val line = estimate?.lineId
                    log(EventType.ARRIVED, event.stationId, line, estimate?.probability,
                        "stops=${event.stops} next=${event.nextStationId} route=${estimate?.routeId} travel=${estimate?.travelRouteId}")
                    detectPassed(event.stationId, event.previousStopped, estimate)
                    if (controller.state.value.transit == TransitMode.BRT) measureBrtHop(event.stationId)
                    if (controller.state.value.transit == TransitMode.METRO) matchTrain(event.stationId, estimate)
                    if (event.stops) {
                        // No questions while tracking (Nov 2026): the station is shown and notified, not asked.
                        val ask = false
                        if (ask) {
                            controller.publish {
                                it.copy(pendingFeedback = FeedbackRequest(event.stationId, line, System.currentTimeMillis()))
                            }
                            log(EventType.ASK, event.stationId, line)
                        }
                        val transfer = transferText(event.stationId, estimate)
                        if (transfer != null && transferRungAt != event.stationId) {
                            transferRungAt = event.stationId
                            log(EventType.PRE_ALARM, event.stationId, line, detail = "transfer")
                            alarm.ring(network, event.stationId, settings, transfer)
                            controller.publish { it.copy(alarmRinging = true) }
                        } else if (transfer == null) {
                            arrivals.onArrived(network, event.stationId, event.nextStationId, settings, ask, line, null)
                        }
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

    /** One feature went on or off: the journal session follows (a survey while collecting) and the UI is told. */
    private suspend fun applyFeatures() {
        if (sessionMode() != mode) {
            closeSession()
            // A stop may have arrived while the session was being closed.
            if (loopJob?.isActive != true) return
            mode = sessionMode()
            openSessionIfNeeded()
            if (loopJob?.isActive != true) {
                closeSession()
                return
            }
            controller.publish { it.copy(sessionId = sessionId, recordedScans = 0, marks = 0) }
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
                destinationReached = false
                controller.clearTrip()
                passes.reset(); leftMetro.reset(); walking.reset(); transferRungAt = null
                gpsTracker.stop()
            }
            TrackingMode.SURVEY -> { surveyOn = false; surveyBrt = false }
        }
        if (!tripOn && !surveyOn) { shutdown(); return }
        notificationGate.reset()
        lifecycleScope.launch { applyFeatures() }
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

    /** Re-posts the live notification when what it shows changed. */
    @SuppressLint("MissingPermission")
    private fun refreshNotification() {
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
        brtEngine = null
        brtGps = null
        gpsTracker.stop()
        arbiter.reset()
        learned.clear()
        metroHeardAt = 0L
        tripOn = false; surveyOn = false; surveyBrt = false
        brtHopsS.clear()
        lastBrtArrival = null
        matcher = null
        advisor = null
        pressure.stop()
        alarm.stop()
        overlay.dismiss()
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        destinationReached = false
        passes.reset()
        leftMetro.reset()
        pacedMs = 0L
        walking.reset()
        notificationGate.reset()
        // A trip ends with the tracking; otherwise its alarm would ring again on a later ride.
        controller.clearTrip()
        controller.publish {
            it.copy(running = false, sessionId = null, alarmRinging = false, estimate = Estimate.Empty, snapshot = null,
                pendingFeedback = null, schedule = null, passedStationIds = emptyList(), notes = 0,
                transit = TransitMode.METRO, gpsOn = false, gps = null, trackingOn = false, surveyOn = false,
                brtStopId = null, brtStopDistanceM = null)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (loopJob != null || sessionId != null) shutdown()
        gpsTracker.release()
        speaker.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TrackingService"
        /** Buses: shorter hops than trains (BRT stations are about 500 m apart). */
        private val BRT_CONFIG = EngineConfig(meanHopSeconds = 90.0)
        const val ACTION_START = "ir.metroyab.action.START"
        const val ACTION_STOP = "ir.metroyab.action.STOP"
        const val ACTION_STOP_ALARM = "ir.metroyab.action.STOP_ALARM"
        const val ACTION_FEEDBACK = "ir.metroyab.action.FEEDBACK"
        const val EXTRA_MODE = "mode"
        const val EXTRA_STATION = "station"
        const val EXTRA_CORRECT = "correct"

        private const val MIN_GAP_MS = 500L
        /** The GPS stays off while metro cells are heard; on after this long without them. */
        private const val FIX_MAX_AGE_MS = 10_000L
        /** A rougher fix cannot tell which of two stops 500 m apart it is at. */
        private const val SNAP_MAX_ACCURACY_M = 100f
        private const val GPS_AFTER_METRO_SILENT_MS = 20_000L
        private const val GPS_BURSTS_AFTER_MS = 3 * 60_000L
        private const val GPS_BURST_PERIOD_S = 60L
        private const val GPS_BURST_ON_S = 10L
        /** A measured BRT hop counts within these bounds (s); the last few are kept. */
        private const val BRT_HOP_MIN_S = 30
        private const val BRT_HOP_MAX_S = 600
        private const val BRT_HOPS_KEPT = 8
        /** A marked BRT station's position is learned only from a fix this precise. */
        private const val MARK_FIX_ACCURACY_M = 20f
        private const val FEEDBACK_TIMEOUT_MS = 3 * 60_000L
        private const val NOTE_MAX_CHARS = 1000
        private const val MAX_TRACKING_MS = 4 * 60 * 60 * 1000L
    }
}
