package ir.metromax.engine

import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import kotlin.math.exp
import kotlin.math.min

/**
 * Discrete Bayes filter over all stations.
 *
 * predict: while moving, probability flows to neighbouring stations along the network
 *          (the train can only reach the next/previous station);
 * update:  stations backed by the cells heard right now are multiplied up.
 */
class BeliefTracker(private val network: MetroNetwork, private val config: EngineConfig) {

    private val ids: IntArray = network.stations.map { it.id }.toIntArray()
    private val index: Map<Int, Int> = ids.withIndex().associate { (i, id) -> id to i }
    private val neighborIdx: Array<IntArray> = Array(ids.size) { i ->
        network.neighbors[ids[i]].orEmpty().mapNotNull(index::get).toIntArray()
    }

    private var belief = DoubleArray(ids.size) { 1.0 / ids.size }
    private var lastPredictMillis: Long? = null

    fun reset() {
        belief.fill(1.0 / ids.size)
        lastPredictMillis = null
    }

    /** Concentrate the belief on a station the user confirmed. */
    fun pin(stationId: Int) {
        val i = index[stationId] ?: return
        val rest = (1 - config.pinStrength) / (ids.size - 1).coerceAtLeast(1)
        belief.fill(rest)
        belief[i] = config.pinStrength
    }

    /**
     * A soft nudge towards a station the user is only expected at (the start of a planned trip): the belief moves a
     * little [weight] of the way to it, far from the confidence an announcement needs. Real evidence still decides.
     */
    fun hint(stationId: Int, weight: Double = HINT_WEIGHT) {
        val i = index[stationId] ?: return
        for (k in belief.indices) belief[k] *= (1 - weight)
        belief[i] += weight
    }

    fun predict(nowMillis: Long, motion: MotionState) {
        val last = lastPredictMillis
        lastPredictMillis = nowMillis
        if (last == null || ids.isEmpty()) return
        val dt = (nowMillis - last) / 1000.0
        if (dt <= 0) return
        if (dt > config.maxPredictGapSeconds) {
            reset()
            lastPredictMillis = nowMillis
            return
        }
        val rate = when (motion) {
            MotionState.MOVING -> 1.0 / config.meanHopSeconds
            MotionState.STILL -> config.stillLeakPerSecond
            MotionState.UNKNOWN -> config.unknownRatePerSecond
        }
        val q = min(0.9, 1 - exp(-rate * dt))
        val next = DoubleArray(ids.size)
        for (i in ids.indices) {
            val nbrs = neighborIdx[i]
            if (nbrs.isEmpty()) {
                next[i] += belief[i]
                continue
            }
            next[i] += (1 - q) * belief[i]
            val share = q * belief[i] / nbrs.size
            for (j in nbrs) next[j] += share
        }
        belief = next
        mixUniform()
    }

    /** Returns false when the evidence carried no information. */
    fun update(evidence: Evidence, pathStations: Set<Int> = emptySet()): Boolean {
        if (evidence.isEmpty || ids.isEmpty()) return false
        for (i in ids.indices) {
            val score = evidence.scores[ids[i]] ?: 0.0
            var factor = exp(score)
            if (ids[i] in pathStations) factor *= config.pathBias
            belief[i] *= factor
        }
        normalize()
        return true
    }

    /** The user said "not here": make this station unlikely (cells may still bring it back). */
    fun suppress(stationId: Int, factor: Double = 0.05) {
        val i = index[stationId] ?: return
        belief[i] *= factor
        normalize()
    }

    fun probabilityOf(stationId: Int): Double = index[stationId]?.let { belief[it] } ?: 0.0

    /**
     * The [k] most likely stations. A partial selection, not a full sort of all ~150
     * stations on every scan (it was a visible share of the scan, Nov 2026 profile).
     */
    fun top(k: Int): List<Pair<Int, Double>> {
        val best = IntArray(k) { -1 }
        for (i in ids.indices) {
            var j = k - 1
            if (best[j] >= 0 && belief[best[j]] >= belief[i]) continue
            while (j > 0 && (best[j - 1] < 0 || belief[best[j - 1]] < belief[i])) {
                best[j] = best[j - 1]
                j--
            }
            best[j] = i
        }
        return best.filter { it >= 0 }.map { ids[it] to belief[it] }
    }

    private fun mixUniform() {
        val u = config.teleport / ids.size
        for (i in ids.indices) belief[i] = belief[i] * (1 - config.teleport) + u
        normalize()
    }

    private fun normalize() {
        val sum = belief.sum()
        if (sum <= 0 || sum.isNaN()) {
            belief.fill(1.0 / ids.size)
            return
        }
        for (i in ids.indices) belief[i] /= sum
    }

    private companion object {
        /** How far a planned origin pulls the belief: well under the bar for announcing a station. */
        const val HINT_WEIGHT = 0.3
    }
}
