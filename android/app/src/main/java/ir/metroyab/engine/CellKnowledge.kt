package ir.metroyab.engine

import ir.metroyab.model.CellObservation
import ir.metroyab.model.NeighborKey
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.ServingKey
import kotlin.math.ln

/** p = probability of being at [stationId] given that the cell is heard (from the reference DB). */
data class StationLikelihood(val stationId: Int, val p: Double, val lineId: String? = null, val routeId: String? = null)

/** Verified cell -> station mappings, held in memory for fast lookups on every scan. */
class CellKnowledge(
    private val serving: Map<ServingKey, List<StationLikelihood>>,
    private val neighbor: Map<NeighborKey, List<StationLikelihood>>,
) {
    val servingCellCount: Int get() = serving.size
    val isEmpty: Boolean get() = serving.isEmpty() && neighbor.isEmpty()

    fun forServing(key: ServingKey): List<StationLikelihood> = serving[key].orEmpty()
    fun forNeighbor(key: NeighborKey): List<StationLikelihood> = neighbor[key].orEmpty()

    /** Which platform (line) of [stationId] the serving cells in [snapshot] point at, if any. */
    fun platformLine(snapshot: RadioSnapshot, stationId: Int): String? =
        snapshot.cells.mapNotNull { c -> c.servingKey?.let(::forServing) }
            .flatten()
            .filter { it.stationId == stationId && it.lineId != null }
            .groupingBy { it.lineId!! }.eachCount()
            .maxByOrNull { it.value }?.key

    /** Which direction's platform of [stationId] the serving cells point at, if they tell. */
    fun platformRoute(snapshot: RadioSnapshot, stationId: Int): String? =
        snapshot.cells.mapNotNull { c -> c.servingKey?.let(::forServing) }
            .flatten()
            .filter { it.stationId == stationId && it.routeId != null }
            .groupingBy { it.routeId!! }.eachCount()
            .maxByOrNull { it.value }?.key

    /** Stations a cell is mapped to, preferring the full serving identity. */
    fun stationsFor(cell: CellObservation): List<StationLikelihood> =
        cell.servingKey?.let(::forServing)?.takeIf { it.isNotEmpty() }
            ?: cell.neighborKey?.let(::forNeighbor).orEmpty()

    companion object {
        val Empty = CellKnowledge(emptyMap(), emptyMap())
    }
}

/** Per-station log-likelihood boosts derived from one scan. */
data class Evidence(
    val scores: Map<Int, Double>,
    val knownServing: Int,
    val unknownServing: Int,
) {
    val isEmpty: Boolean get() = scores.isEmpty()
}

object EvidenceBuilder {
    /** @param expectedNext next station in the direction of travel, if known (see [EngineConfig.directionBias]). */
    fun build(snapshot: RadioSnapshot, knowledge: CellKnowledge, config: EngineConfig, expectedNext: Int? = null): Evidence {
        val scores = HashMap<Int, Double>()
        var known = 0
        var unknown = 0
        val seenNeighbors = HashSet<Any>()
        for (cell in snapshot.cells) {
            val serving = cell.servingKey?.let(knowledge::forServing).orEmpty()
            if (cell.registered) {
                if (serving.isNotEmpty()) known++ else unknown++
            }
            if (serving.isNotEmpty()) {
                val signal = signalFactor(cell.rsrp, config)
                serving.forEach { scores.merge(it.stationId, config.servingWeight * it.p * signal, Double::plus) }
                continue
            }
            val key = cell.neighborKey ?: continue
            if (!seenNeighbors.add(key)) continue
            knowledge.forNeighbor(key).forEach {
                scores.merge(it.stationId, config.neighborWeight * it.p, Double::plus)
            }
        }
        if (expectedNext != null && config.directionBias > 1.0) {
            scores.computeIfPresent(expectedNext) { _, s -> s + ln(config.directionBias) }
        }
        return Evidence(scores, known, unknown)
    }

    fun signalFactor(rsrp: Int?, config: EngineConfig): Double {
        if (!config.signalWeighting || rsrp == null) return 1.0
        val span = (config.signalFullDbm - config.signalWeakDbm).toDouble()
        return ((rsrp - config.signalWeakDbm) / span).coerceIn(config.signalMinFactor, 1.0)
    }
}
