package ir.metromax.engine

import ir.metromax.model.GpsFix
import ir.metromax.model.distanceM

/** A later stop needs a real interruption and two independent fixes advancing on its inbound hop. */
internal class BusProgress {
    private var inbound: GpsFix? = null
    private var departureDistance = 0.0
    private var last: GpsFix? = null
    private var lastObservation: Long? = null
    private var resumedAt: Long? = null
    private var gapAt: Long? = null
    private var candidate: Int? = null
    private var first: GpsFix? = null
    private var firstDistance = 0.0
    private var remaining: Double? = null
    var reversing = false
        private set

    fun reset() {
        last = null
        lastObservation = null
        advance()
    }

    fun advance() {
        gapAt = null
        resumedAt = null
        candidate = null
        first = null
        remaining = null
        inbound = null
        reversing = false
    }

    fun observe(fix: GpsFix, onHop: Boolean): Boolean {
        val observed = lastObservation
        if (observed != null && fix.timeMillis <= observed) return false
        val prior = last
        if (prior != null) {
            val elapsed = fix.timeMillis - prior.timeMillis
            if (elapsed <= 0 || distanceM(prior.lat, prior.lon, fix.lat, fix.lon) >
                MAX_MPS * elapsed / 1000 + fix.accuracyM + prior.accuracyM) return false
            if (observed != null && fix.timeMillis - observed >= GAP_MS) {
                advance()
                gapAt = observed
                resumedAt = fix.timeMillis
            }
        }
        lastObservation = fix.timeMillis
        if (resumedAt?.let { fix.timeMillis - it > RECOVERY_MS } == true) advance()
        if (!onHop && !recovering()) return false
        last = fix
        return true
    }

    fun forward(distance: Double, error: Float): Boolean {
        if (!distance.isFinite()) return false
        val before = remaining
        remaining = distance
        reversing = before != null && distance > before + maxOf(error.toDouble(), MIN_MOVE_M)
        return !reversing
    }

    /** Two precise fixes straddling a platform can prove passage between location callbacks. */
    fun passed(fix: GpsFix, stop: Pair<Double, Double>, from: Double, accurate: Boolean): Boolean {
        val start = inbound
        val advancing = from > departureDistance + MIN_MOVE_M
        departureDistance = from
        inbound = fix.takeIf { accurate }
        if (!advancing || !accurate || start == null || fix.timeMillis - start.timeMillis !in 1..CONFIRM_MS) return false
        val before = distanceM(start.lat, start.lon, stop.first, stop.second)
        val after = distanceM(fix.lat, fix.lon, stop.first, stop.second)
        if (maxOf(before, after) > PASS_WINDOW_M || minOf(before, after) < MIN_MOVE_M) return false
        val moved = distanceM(start.lat, start.lon, fix.lat, fix.lon)
        if (moved < MIN_MPS * (fix.timeMillis - start.timeMillis) / 1000) return false
        val along = (before * before + moved * moved - after * after) / (2 * moved)
        return along in MIN_MOVE_M..(moved - MIN_MOVE_M) && before * before - along * along <=
            PASS_ERROR_M * PASS_ERROR_M && from > after
    }

    fun recovering() = gapAt != null

    fun recover(id: Int, fix: GpsFix, distance: Double, travel: Double): Boolean {
        val gap = gapAt ?: return false
        if (travel > (fix.timeMillis - gap) * MAX_MPS / 1000 + fix.accuracyM) return false
        val start = first
        if (start == null || candidate != id || fix.timeMillis - start.timeMillis > CONFIRM_MS) {
            first = fix
            firstDistance = distance
            candidate = id
            return false
        }
        val seconds = (fix.timeMillis - start.timeMillis) / 1000.0
        val progress = firstDistance - distance
        return seconds > 0 && progress >= maxOf(MIN_MOVE_M, fix.accuracyM.toDouble()) &&
            progress / seconds in MIN_MPS..MAX_MPS && (fix.speedMps ?: MIN_MPS.toFloat()) >= MIN_MPS
    }

    private companion object {
        const val PASS_WINDOW_M = 120.0
        const val PASS_ERROR_M = 20.0
        const val RECOVERY_MS = 30_000L
        const val GAP_MS = 20_000L
        const val CONFIRM_MS = 15_000L
        const val MIN_MOVE_M = 12.0
        const val MIN_MPS = 2.5
        const val MAX_MPS = 40.0
    }
}
