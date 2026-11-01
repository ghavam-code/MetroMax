package ir.metroyab.engine

import ir.metroyab.model.CellObservation
import ir.metroyab.model.NeighborKey
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.ServingKey

/** p = probability of being at [stationId] given that the cell is heard (from the reference DB). */
data class StationLikelihood(val stationId: Int, val p: Double)

/** Verified cell -> station mappings, held in memory for fast lookups on every scan. */
class CellKnowledge(
    private val serving: Map<ServingKey, List<StationLikelihood>>,
    private val neighbor: Map<NeighborKey, List<StationLikelihood>>,
) {
    val servingCellCount: Int get() = serving.size
    val isEmpty: Boolean get() = serving.isEmpty() && neighbor.isEmpty()

    fun forServing(key: ServingKey): List<StationLikelihood> = serving[key].orEmpty()
    fun forNeighbor(key: NeighborKey): List<StationLikelihood> = neighbor[key].orEmpty()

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
    fun build(snapshot: RadioSnapshot, knowledge: CellKnowledge, config: EngineConfig): Evidence {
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
                serving.forEach { scores.merge(it.stationId, config.servingWeight * it.p, Double::plus) }
                continue
            }
            val key = cell.neighborKey ?: continue
            if (!seenNeighbors.add(key)) continue
            knowledge.forNeighbor(key).forEach {
                scores.merge(it.stationId, config.neighborWeight * it.p, Double::plus)
            }
        }
        return Evidence(scores, known, unknown)
    }
}
