package ir.metromax.engine.detection

import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.distanceM

/** A single nearby stop, including a walk past its entrance, never proves boarding. */
internal class BrtEvidence(private val bus: MetroNetwork?) {
    private var start: Pair<Int, GpsFix>? = null
    private var lastTime = 0L
    private var observations = 0

    fun reset() {
        start = null
        lastTime = 0
        observations = 0
    }

    /** Require distinct positions, vehicle speed and two ordered stops on one line. */
    fun moved(stop: Int?, fix: GpsFix): Boolean {
        if (bus == null || fix.timeMillis <= lastTime) return false
        if (fix.timeMillis - lastTime > DetectionConfig.RECENT_MS) reset()
        lastTime = fix.timeMillis
        val first = start
        if (first == null || fix.timeMillis - first.second.timeMillis > DetectionConfig.MAX_HOP_MS) {
            if (stop != null) {
                start = stop to fix
                observations = 1
            }
            return false
        }
        observations++
        if (stop == null || stop == first.first || observations < MIN_SAMPLES) return false
        val duration = fix.timeMillis - first.second.timeMillis
        val distance = distanceM(first.second.lat, first.second.lon, fix.lat, fix.lon)
        if (duration < DetectionConfig.NORMAL_MS || distance < DetectionConfig.MIN_BUS_TRAVEL_M ||
            distance < MIN_M_PER_MS * duration) return false
        return bus.routes.any { route ->
            val ids = route.stopIds
            val index = ids.indexOf(first.first)
            index >= 0 && ids.indexOf(stop) - index in 1..MAX_STOPS
        }
    }

    private companion object {
        const val MIN_SAMPLES = 3
        const val MIN_M_PER_MS = 0.003
        const val MAX_STOPS = 3
    }
}
