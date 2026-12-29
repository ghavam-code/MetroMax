package ir.metromax.diagnostics

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.os.SystemClock
import ir.metromax.BuildConfig
import ir.metromax.model.GpsFix
import java.io.File

/**
 * Event counters for the admin diagnostics page. Nothing here starts GPS, a scan, a timer or a wake lock.
 * The passenger edition leaves every method as a no-op.
 */
object ResourceDiagnostics {
    private var scope: CoroutineScope? = null
    private const val LAST = "resource-diagnostics-last.txt"

    private val storage by lazy { Dispatchers.IO.limitedParallelism(1) }
    private var dir: File? = null
    private var attachedAt = 0L
    private var gpsOnAt = 0L
    private var gpsOnMs = 0L
    private var gpsStarts = 0
    private var gpsStops = 0
    private var gpsFixes = 0
    private var lastFixAt = 0L
    private var lastFixGap = 0L
    private var lastFixAccuracy: Float? = null
    private var lastFixAgeBase = 0L
    private var cellScans = 0
    private val modem = mutableMapOf<Int, ModemCounts>()

    /** Null slot denotes the default manager with no identifiable SIM slot. */
    @Synchronized
    fun onModem(slot: Int?, submitted: Boolean, success: Boolean, timeout: Boolean) {
        if (!BuildConfig.ADMIN_EDITION || !enabled.value) return
        val key = slot ?: -1
        val old = modem[key] ?: ModemCounts(0, 0, 0, 0)
        modem[key] = ModemCounts(
            old.requests + if (submitted) 1 else 0,
            old.replies + if (success) 1 else 0,
            old.timeouts + if (timeout) 1 else 0,
            old.errors + if (!success && !timeout) 1 else 0
        )
    }
    private var firstCellAt = 0L
    private var lastCellAt = 0L
    private var lastCellGap = 0L
    private val cellBySlot = mutableMapOf<Int, Int>()
    private var clients = emptyList<String>()
    private var reasons = emptyList<String>()
    private var hardwareOn = false
    private var tripOn = false
    private var surveyOn = false
    private var autoLog = false
    private var vehicle = "none"
    private var undergroundHold = false
    private var serviceAt = 0L
    private var wakeAt = 0L
    private var wakeHeld = false
    private var lastRide: DiagnosticsSnapshot? = null

    private const val ENABLED = "enabled"
    private const val PREFS = "resource_diagnostics"
    private var choiceMade = false
    private val collecting = kotlinx.coroutines.flow.MutableStateFlow(false)
    val enabled: kotlinx.coroutines.flow.StateFlow<Boolean> = collecting

    /** Stop collection independently of the tracking service and discard the unfinished window. */
    @Synchronized
    fun setEnabled(context: Context, value: Boolean) {
        if (!BuildConfig.ADMIN_EDITION) return
        val app = context.applicationContext
        choiceMade = true
        applyChoice(value)
        scope?.launch(storage) {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(ENABLED, value) }
        }
    }

    @Synchronized
    private fun applyChoice(value: Boolean) {
        clients = emptyList()
        reasons = emptyList()
        hardwareOn = false
        gpsOnAt = 0L
        resetRide()
        collecting.value = value
    }

    fun attach(context: Context, appScope: CoroutineScope) {
        if (!BuildConfig.ADMIN_EDITION) return
        scope = appScope
        attachedAt = SystemClock.elapsedRealtime()
        appScope.launch(storage) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val initial = prefs.getBoolean(ENABLED, true)
            synchronized(this@ResourceDiagnostics) {
                if (!choiceMade) applyChoice(initial)
            }
            val file = File(context.applicationContext.noBackupFilesDir, LAST)
            dir = file.parentFile
            try {
                if (file.isFile) {
                    val saved = DiagnosticsReport.read(file.readText())
                    synchronized(this@ResourceDiagnostics) {
                        if (lastRide == null) lastRide = saved
                    }
                }
            } catch (e: java.io.IOException) {
                Log.w("ResourceDiagnostics", "Cannot read last trip", e)
            }
        }
    }

    @Synchronized
    fun onClients(active: List<String>, on: Boolean) {
        if (!BuildConfig.ADMIN_EDITION || !enabled.value) return
        // The listener may already be registered when collection resumes.
        if (hardwareOn != on) return onReceiver(on, active)
        clients = active.distinct()
        reasons = clients
    }

    @Synchronized
    fun onReceiver(on: Boolean, active: List<String>) {
        if (!BuildConfig.ADMIN_EDITION || !enabled.value) return
        val now = SystemClock.elapsedRealtime()
        if (on && !hardwareOn) {
            gpsStarts++
            gpsOnAt = now
        } else if (!on && hardwareOn) {
            gpsStops++
            if (gpsOnAt > 0L) gpsOnMs += now - gpsOnAt
            gpsOnAt = 0L
        }
        hardwareOn = on
        clients = active.distinct()
        reasons = clients
    }

    @Synchronized
    fun onFix(fix: GpsFix?) {
        if (!BuildConfig.ADMIN_EDITION || !enabled.value || fix == null) return
        val now = SystemClock.elapsedRealtime()
        gpsFixes++
        if (lastFixAt > 0L) lastFixGap = now - lastFixAt
        lastFixAt = now
        lastFixAccuracy = fix.accuracyM.takeIf { it.isFinite() && it < Float.MAX_VALUE }
        lastFixAgeBase = fix.timeMillis
    }

    @Synchronized
    fun onCellScan(slots: Collection<Int>) {
        if (!BuildConfig.ADMIN_EDITION || !enabled.value) return
        val now = SystemClock.elapsedRealtime()
        if (cellScans == 0) firstCellAt = now
        cellScans++
        if (lastCellAt > 0L) lastCellGap = now - lastCellAt
        lastCellAt = now
        slots.forEach { slot -> cellBySlot[slot] = (cellBySlot[slot] ?: 0) + 1 }
    }

    /** Exclude map use before the service starts, keeping a continuous trip and survey in one window. */
    @Synchronized
    fun beginRide(trip: Boolean, survey: Boolean) {
        if (!BuildConfig.ADMIN_EDITION || !enabled.value) return
        if (serviceAt == 0L) {
            resetRide()
            serviceAt = attachedAt
        }
        tripOn = trip
        surveyOn = survey
    }

    @Synchronized
    fun onTracking(
        trip: Boolean,
        survey: Boolean,
        logging: Boolean,
        rideVehicle: String,
        underground: Boolean,
        wake: Boolean,
    ) {
        if (!BuildConfig.ADMIN_EDITION || !enabled.value) return
        tripOn = trip
        surveyOn = survey
        autoLog = logging && !survey
        vehicle = rideVehicle
        undergroundHold = underground
        if ((trip || survey) && serviceAt == 0L) serviceAt = SystemClock.elapsedRealtime()
        if (!trip && !survey) serviceAt = 0L
        if (wake && !wakeHeld) wakeAt = SystemClock.elapsedRealtime()
        if (!wake) wakeAt = 0L
        wakeHeld = wake
    }

    @Synchronized
    fun endRide() {
        if (!BuildConfig.ADMIN_EDITION || !enabled.value) return
        if (serviceAt == 0L) return
        val ended = snapshotLocked()
        lastRide = ended
        resetRide()
        scope?.launch(storage) {
            val folder = dir ?: return@launch
            try {
                File(folder, LAST).writeText(DiagnosticsReport.markdown(ended, null))
            } catch (e: java.io.IOException) {
                Log.w("ResourceDiagnostics", "Cannot save last trip", e)
            }
        }
    }

    @Synchronized
    fun snapshot(): DiagnosticsSnapshot = snapshotLocked()

    @Synchronized
    fun lastSnapshot(): DiagnosticsSnapshot? = lastRide

    fun markdown(): String = DiagnosticsReport.markdown(snapshot(), lastSnapshot())

    private fun snapshotLocked(): DiagnosticsSnapshot {
        val now = SystemClock.elapsedRealtime()
        val onMs = gpsOnMs + if (hardwareOn && gpsOnAt > 0L) now - gpsOnAt else 0L
        val wall = System.currentTimeMillis()
        return DiagnosticsSnapshot(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            reportMs = if (attachedAt > 0L) now - attachedAt else 0L,
            gpsRequested = clients.isNotEmpty(),
            gpsRegistered = hardwareOn,
            gpsReasons = reasons,
            gpsClients = clients,
            gpsOnMs = onMs,
            gpsStarts = gpsStarts,
            gpsStops = gpsStops,
            gpsFixes = gpsFixes,
            gpsFixGapMs = lastFixGap.takeIf { it > 0L },
            lastFixAgeMs = lastFixAgeBase.takeIf { it > 0L }?.let { (wall - it).coerceAtLeast(0L) },
            lastFixAccuracyM = lastFixAccuracy,
            meanCellGapMs = meanScanGap(firstCellAt, lastCellAt, cellScans),
            cellScans = cellScans,
            cellScanGapMs = lastCellGap.takeIf { it > 0L },
            cellBySlot = cellBySlot.toMap(),
            modem = modem.toMap(),
            tripOn = tripOn,
            surveyOn = surveyOn,
            autoLog = autoLog,
            vehicle = vehicle,
            undergroundHold = undergroundHold,
            serviceMs = if (serviceAt > 0L) now - serviceAt else 0L,
            wakeHeld = wakeHeld,
            wakeMs = if (wakeHeld && wakeAt > 0L) now - wakeAt else 0L,
        )
    }

    private fun resetRide() {
        attachedAt = SystemClock.elapsedRealtime()
        gpsOnMs = 0L
        lastFixAt = 0L
        lastFixAccuracy = null
        lastFixAgeBase = 0L
        lastCellAt = 0L
        tripOn = false
        surveyOn = false
        autoLog = false
        vehicle = "none"
        undergroundHold = false
        wakeAt = 0L
        wakeHeld = false
        if (hardwareOn) gpsOnAt = SystemClock.elapsedRealtime()
        gpsStarts = 0
        gpsStops = 0
        gpsFixes = 0
        lastFixGap = 0L
        cellScans = 0
        lastCellGap = 0L
        cellBySlot.clear()
        modem.clear()
        serviceAt = 0L
    }

}
