package ir.metromax.tracking

import ir.metromax.engine.Estimate
import ir.metromax.engine.GpsJamFilter
import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.sensors.GpsTracker

/**
 * When the satellite receiver is on, in one place: all through a manual survey (recorded with every scan), for a
 * ground-level station ahead on a trip
 * ([SurfaceWatch]) and for the BRT dot and learning ([BrtWatch.gpsWanted]). An automatic ride log does not keep
 * the receiver on. Everything else of the service only reads [fix].
 */
class GpsPolicy(val tracker: GpsTracker, private val brt: BrtWatch) {
    private val surface = SurfaceWatch()
    private val gpsClient = GpsTracker.Client()
    private val surveyClient = GpsTracker.Client()

    /** Manual collection owns its own request so stopping it immediately restores the trip policy. */
    fun survey(enabled: Boolean) = tracker.setWanted(surveyClient, enabled, why = "survey")
    private val jam = GpsJamFilter()
    private var observeRoadUntil = 0L
    private val evidence = UndergroundEvidence()
    var undergroundHeld = false
        private set

    /** Do not cut a GPS burst short between the first two bus stops. */
    fun observeRoad(now: Long) {
        if (now >= observeRoadUntil) observeRoadUntil = now + ir.metromax.engine.detection.DetectionConfig.MAX_HOP_MS
    }

    val isOn: Boolean get() = tracker.isOn
    val latest: GpsFix? get() = tracker.latest

    /** The receiver's newest fix while it is on, as it came (what surveys record). */
    val raw: GpsFix? get() = tracker.latest?.takeIf { tracker.isOn }

    /** The fix the tracking may trust: [raw] unless the receiver is jammed ([GpsJamFilter]); set once per scan by [read]. */
    var fix: GpsFix? = null
        private set

    /** The receiver may advance while a scan runs. Record exactly what the filter inspected. */
    var sample: GpsFix? = null
        private set

    fun read(): GpsFix? {
        sample = raw
        return jam.accept(sample).also { fix = it }
    }

    /** Switches the receiver and returns a station when its approach warning is due. */
    fun afterScan(
        metro: MetroNetwork?,
        estimate: Estimate,
        now: Long,
        tripOn: Boolean,
        surveyOn: Boolean,
        /** A BRT trip is followed: the receiver stays on all the way, and no metro approach is warned of. */
        brtRide: Boolean = false,
        /** A phone call keeps the cells from being read: the receiver stands in for every station ([CallGpsFallback]). */
        callFallback: Boolean = false,
    ): Int? {
        val atSurface = tripOn && !brtRide && (surface.wanted(metro, estimate) || callFallback)
        val station = estimate.stationId
        undergroundHeld = evidence.update(
            tripOn && !brtRide && !atSurface,
            station?.takeIf { metro != null && it in metro.stationById && !metro.isSurface(it, estimate.lineId) },
            estimate.probability, estimate.knownServing, estimate.unknownServing,
        )
        if (undergroundHeld) observeRoadUntil = 0L
        if (surveyOn) survey(true)
        val wanted = tripOn && GpsNeed.receiverOn(
            surveyOn = false,
            surveyOnBrtLine = false,
            tripOn = tripOn,
            brtRide = brtRide,
            surfaceWanted = atSurface,
            callFallback = callFallback,
            observeRoad = tripOn && now < observeRoadUntil,
            undergroundHold = undergroundHeld,
            burstWanted = brt.gpsWanted(
                now,
                tracking = tripOn,
                surveying = false,
                surveyOnBrtLine = false
            ),
        )
        tracker.setWanted(
            gpsClient,
            wanted,
            why = gpsWhy(
                brtRide, atSurface, callFallback,
                tripOn && now < observeRoadUntil, undergroundHeld, wanted,
            ),
        )
        return if (tripOn && !brtRide) surface.check(metro, estimate, fix, now) else null
    }

    /** Rearms the approach warning for the next trip. */
    fun resetTrip() {
        observeRoadUntil = 0L
        evidence.reset()
        undergroundHeld = false
        surface.reset()
    }

    fun stop() {
        resetTrip(); jam.reset(); fix = null; sample = null
        tracker.setWanted(gpsClient, false, why = "trip")
    }

    fun release() {
        tracker.release(surveyClient)
        tracker.release(gpsClient)
    }

    private fun gpsWhy(
        brtRide: Boolean,
        atSurface: Boolean,
        callFallback: Boolean,
        observeRoad: Boolean,
        undergroundHold: Boolean,
        wanted: Boolean,
    ): String = when {
        brtRide -> "brt"
        callFallback -> "call"
        atSurface -> "surface"
        observeRoad -> "road"
        undergroundHold && !wanted -> "underground"
        wanted -> "burst"
        else -> "trip"
    }
}
