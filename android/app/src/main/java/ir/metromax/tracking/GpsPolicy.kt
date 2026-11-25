package ir.metromax.tracking

import ir.metromax.engine.Estimate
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

    val isOn: Boolean get() = tracker.isOn
    val latest: GpsFix? get() = tracker.latest

    /** The latest fix while the receiver is on (an old one of a receiver switched off says nothing). */
    val fix: GpsFix? get() = tracker.latest?.takeIf { tracker.isOn }

    /**
     * After every scan: switches the receiver as needed and returns the ground-level station that has
     * just come within reach (to be announced once), or null.
     */
    fun afterScan(
        metro: MetroNetwork?, estimate: Estimate, now: Long, tripOn: Boolean, surveyOn: Boolean, surveyOnBrtLine: Boolean,
    ): Int? {
        // At or before a ground-level station the receiver is on whenever stations are tracked (it helps place the
        // user there, not only the "near" notice of a trip).
        val atSurface = tripOn && surface.wanted(metro, estimate)
        // Survey (admin): the fix is recorded with every scan for the whole ride, to replay and tune the GPS's share later.
        tracker.setWanted(surveyOn || atSurface || brt.gpsWanted(now, tracking = tripOn, surveying = surveyOn, surveyOnBrtLine = surveyOnBrtLine))
        return if (tripOn) surface.check(metro, estimate, fix, now) else null
    }

    /** The trip was set, changed or ended. */
    fun resetTrip() = surface.reset()

    fun stop() { surface.reset(); tracker.stop() }

    fun release() = tracker.release()
}
