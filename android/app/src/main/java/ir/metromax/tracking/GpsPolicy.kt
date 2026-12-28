package ir.metromax.tracking

import ir.metromax.engine.Estimate
import ir.metromax.engine.GpsJamFilter
import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.sensors.GpsTracker

/**
 * When the satellite receiver is on, in one place: all through a survey (recorded with every scan), for a
 * ground-level station ahead on a trip
 * ([SurfaceWatch]) and for the BRT dot and learning ([BrtWatch.gpsWanted]). Everything else of the
 * service only reads [fix].
 */
class GpsPolicy(val tracker: GpsTracker, private val brt: BrtWatch) {
    private val surface = SurfaceWatch()
    private val gpsClient = GpsTracker.Client()
    fun request() = tracker.setWanted(gpsClient, true)
    private val jam = GpsJamFilter()
    private var observeRoadUntil = 0L
    private val evidence = UndergroundEvidence()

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
        surveyOnBrtLine: Boolean,
        /** A BRT trip is followed: the receiver stays on all the way, and no metro approach is warned of. */
        brtRide: Boolean = false,
        /** A phone call keeps the cells from being read: the receiver stands in for every station ([CallGpsFallback]). */
        callFallback: Boolean = false,
    ): Int? {
        val atSurface = tripOn && !brtRide && (surface.wanted(metro, estimate) || callFallback)
        val station = estimate.stationId
        val undergroundHold = evidence.update(
            tripOn && !brtRide && !atSurface,
            station?.takeIf { metro != null && it in metro.stationById && !metro.isSurface(it, estimate.lineId) },
            estimate.probability, estimate.knownServing, estimate.unknownServing,
        )
        if (undergroundHold) observeRoadUntil = 0L
        // Survey (admin): the fix is recorded with every scan for the whole ride, to replay and tune the GPS's share later.
        tracker.setWanted(
            gpsClient,
            GpsNeed.receiverOn(
                surveyOn = surveyOn,
                surveyOnBrtLine = surveyOnBrtLine,
                tripOn = tripOn,
                brtRide = brtRide,
                surfaceWanted = atSurface,
                callFallback = callFallback,
                observeRoad = tripOn && now < observeRoadUntil,
                undergroundHold = undergroundHold,
                burstWanted = brt.gpsWanted(
                    now,
                    tracking = tripOn,
                    surveying = surveyOn,
                    surveyOnBrtLine = surveyOnBrtLine
                ),
            ),
        )
        return if (tripOn && !brtRide) surface.check(metro, estimate, fix, now) else null
    }

    /** Rearms the approach warning for the next trip. */
    fun resetTrip() {
        observeRoadUntil = 0L
        evidence.reset()
        surface.reset()
    }

    fun stop() {
        resetTrip(); jam.reset(); fix = null; sample = null
        tracker.setWanted(gpsClient, false)
    }

    fun release() = tracker.release(gpsClient)
}
