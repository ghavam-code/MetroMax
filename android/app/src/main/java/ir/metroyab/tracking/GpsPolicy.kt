package ir.metroyab.tracking

import ir.metroyab.engine.Estimate
import ir.metroyab.model.GpsFix
import ir.metroyab.model.MetroNetwork
import ir.metroyab.sensors.GpsTracker

/**
 * When the satellite receiver is on, in one place: for a ground-level station ahead on a trip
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
        val atSurface = tripOn && surface.wanted(metro, estimate)
        tracker.setWanted(atSurface || brt.gpsWanted(now, tracking = tripOn, surveying = surveyOn, surveyOnBrtLine = surveyOnBrtLine))
        return surface.check(metro, estimate, fix, now)
    }

    /** The trip was set, changed or ended. */
    fun resetTrip() = surface.reset()

    fun stop() { surface.reset(); tracker.stop() }

    fun release() = tracker.release()
}
