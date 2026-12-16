package ir.metromax.engine

import ir.metromax.model.CellObservation
import ir.metromax.model.NeighborKey
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat
import ir.metromax.model.ServingKey
import kotlin.math.ln

/** p = probability of being at [stationId] given that the cell is heard (from the reference DB). */
data class StationLikelihood(
    val stationId: Int,
    val p: Double,
    val lineId: String? = null,
    val routeId: String? = null
)

/** Verified cell -> station mappings, held in memory for fast lookups on every scan. */
class CellKnowledge(
    private val serving: Map<ServingKey, List<StationLikelihood>>,
    private val neighbor: Map<NeighborKey, List<StationLikelihood>>,
) {
    val servingCellCount: Int get() = serving.size
    val isEmpty: Boolean get() = serving.isEmpty() && neighbor.isEmpty()

    /**
     * LTE base stations (eNB = cell id / 256) whose known sectors all belong to one station.
     * Every metro station has its own eNB per operator (Nov 2026 rides), so a sector never
     * seen before (transfer corridors, other platforms) still says which station it is:
     * at Mahdiyeh the phone sat 80 s on new sectors 96721-11 / 170072-71 while changing
     * lines, the belief drained away and "Ghiyam" was announced.
     */
    private val enbStation: Map<Triple<String, String, Long>, Int> = serving.entries
        .filter { it.key.rat == Rat.LTE }
        .groupBy(
            { Triple(it.key.mcc, it.key.mnc, it.key.cid ushr 8) },
            { e -> e.value.map { it.stationId }.toSet() })
        .mapNotNull { (enb, sets) -> sets.flatten().toSet().singleOrNull()?.let { enb to it } }
        .toMap()

    /** Station -> the operators (mcc, mnc) with a known cell there: can a phone on that operator recognise it at all? */
    private val operatorsAt: Map<Int, Set<Pair<String, String>>> =
        HashMap<Int, MutableSet<Pair<String, String>>>().also { m ->
            for ((key, list) in serving) list.forEach {
                m.getOrPut(it.stationId) { HashSet() }.add(key.mcc to key.mnc)
            }
        }

    /** True when one of the operators serving in [snapshot] has a known cell at [stationId]. */
    fun recognisable(stationId: Int, snapshot: RadioSnapshot): Boolean {
        val known = operatorsAt[stationId] ?: return false
        return snapshot.serving.any { (it.mcc to it.mnc) in known }
    }

    fun forServing(key: ServingKey): List<StationLikelihood> = serving[key].orEmpty()

    /** The station of an unknown sector's base station, when that eNB belongs to one station only. */
    fun forBaseStation(key: ServingKey): Int? =
        if (key.rat == Rat.LTE && key !in serving) enbStation[Triple(
            key.mcc,
            key.mnc,
            key.cid ushr 8
        )] else null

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

    /** How many serving cells in [snapshot] say [stationId]'s platform is the one towards [routeId]. */
    fun platformRouteVotes(snapshot: RadioSnapshot, stationId: Int, routeId: String): Int =
        snapshot.cells.count { c ->
            c.servingKey?.let(::forServing).orEmpty()
                .any { it.stationId == stationId && it.routeId == routeId }
        }

    /** Stations a cell is mapped to, preferring the full serving identity. */
    fun stationsFor(cell: CellObservation): List<StationLikelihood> =
        cell.servingKey?.let(::forServing)?.takeIf { it.isNotEmpty() }
            ?: cell.servingKey?.let(::forBaseStation)?.let { listOf(StationLikelihood(it, 1.0)) }
            ?: cell.neighborKey?.let(::forNeighbor).orEmpty()

    /**
     * These mappings plus cells learned on rides ([learned]: cell -> station -> times heard
     * there; p = the station's share). A verified cell is never overridden by a learned guess,
     * and a learned one counts only once heard [minSamples] times at its station.
     */
    fun plusLearned(learned: Map<ServingKey, Map<Int, Int>>, minSamples: Int): CellKnowledge {
        val merged = HashMap(serving)
        for ((key, byStation) in learned) {
            if (key in merged) continue
            val counted = byStation.filterValues { it >= minSamples }
            val total = counted.values.sum().takeIf { it > 0 } ?: continue
            merged[key] =
                counted.map { (station, n) -> StationLikelihood(station, n.toDouble() / total) }
        }
        return if (merged.size == serving.size) this else CellKnowledge(merged, neighbor)
    }

    companion object {
        val Empty = CellKnowledge(emptyMap(), emptyMap())
    }
}

/** Per-station log-likelihood boosts derived from one scan. */
data class Evidence(
    val scores: Map<Int, Double>,
    val knownServing: Int,
    val unknownServing: Int,
    /** Station -> how many different known cells name it (p >= 0.5): independent witnesses. */
    val support: Map<Int, Int> = emptyMap(),
    /** Only weak shared witnesses, with conflicting or nearly even coverage of the two platforms. */
    val weakSharedOnly: Set<Int> = emptySet(),
) {
    val isEmpty: Boolean get() = scores.isEmpty()

    /** Keeps only stations in [allowed] so a BRT ride's street cells cannot teach the metro elsewhere. */
    fun keeping(allowed: Set<Int>): Evidence {
        if (allowed.isEmpty()) return Evidence(emptyMap(), 0, unknownServing)
        val keptScores = scores.filterKeys { it in allowed }
        if (keptScores.isEmpty()) return Evidence(emptyMap(), 0, unknownServing)
        return copy(
            scores = keptScores,
            support = support.filterKeys { it in allowed },
            weakSharedOnly = weakSharedOnly.intersect(allowed),
            knownServing = knownServing,
        )
    }
}

object EvidenceBuilder {
    /** @param expectedNext next station in the direction of travel, if known (see [EngineConfig.directionBias]). */
    /**
     * @param current the station we are at: an unknown sector of its own base station keeps
     *   us there (transfer corridors), but never announces another station - at Chehel Tan
     *   such a sector covers the approach tunnel, 90 s before the platform.
     */
    fun build(
        snapshot: RadioSnapshot,
        knowledge: CellKnowledge,
        config: EngineConfig,
        expectedNext: Int? = null,
        current: Int? = null,
        /** Which stations the person can be at now. Neighbour matches (not unique: an (arfcn, pci) pair repeats across the city) only count for these. */
        reachable: (Int) -> Boolean = { true },
    ): Evidence {
        val scores = HashMap<Int, Double>()
        var known = 0
        var unknown = 0
        val seenNeighbors = HashSet<Any>()
        val seenWitnesses = HashSet<ServingKey>()
        val support = HashMap<Int, Int>()
        val weakShared = HashSet<Int>()
        val independent = HashSet<Int>()
        val ambiguous = HashSet<Int>()
        for (cell in snapshot.cells) {
            val serving = cell.servingKey?.let(knowledge::forServing).orEmpty()
            if (cell.registered) {
                if (serving.isNotEmpty()) known++ else unknown++
            }
            if (serving.isNotEmpty()) {
                val signal = signalFactor(cell.rsrp, config)
                val currentShare = if (current != null && signal < 1.0 && serving.size > 1)
                    serving.firstOrNull { it.stationId == current }?.p ?: 0.0 else 0.0
                val witness = cell.servingKey
                val fresh = witness != null && seenWitnesses.add(witness)
                for (match in serving) {
                    val id = match.stationId
                    if (match.p >= WITNESS_MIN_P) {
                        if (fresh) support.merge(id, 1, Int::plus)
                        if (id != current) {
                            if (currentShare == 0.0) independent.add(id)
                            else {
                                weakShared.add(id)
                                if (match.p <= currentShare * MAX_AMBIGUOUS_ODDS) ambiguous.add(id)
                            }
                        }
                    }
                    scores.merge(id, config.servingWeight * match.p * signal, Double::plus)
                }
                continue
            }
            // A new sector of the current station's base station: nearly as good as a known cell.
            // Another station's base station counts only when heard strongly, as on its platform (its weak
            // sectors reach into the approach tunnel). Without this a station was never announced on a
            // sector not seen before: Mohammadiyeh at -73 dBm stayed "Mahdiyeh" for a whole wrong-way hop.
            val enb = if (cell.registered) cell.servingKey?.let(knowledge::forBaseStation)
                ?.takeIf {
                    it == current || (cell.rsrp ?: Int.MIN_VALUE) >= config.otherBaseStationMinDbm
                } else null
            if (enb != null) {
                known++
                unknown--
                scores.merge(
                    enb,
                    config.servingWeight * config.baseStationFactor * signalFactor(
                        cell.rsrp,
                        config
                    ),
                    Double::plus
                )
                continue
            }
            val key = cell.neighborKey ?: continue
            if (!seenNeighbors.add(key)) continue
            knowledge.forNeighbor(key).filter { reachable(it.stationId) }.forEach {
                scores.merge(it.stationId, config.neighborWeight * it.p, Double::plus)
            }
        }
        if (expectedNext != null && config.directionBias > 1.0) {
            scores.computeIfPresent(expectedNext) { _, s -> s + ln(config.directionBias) }
        }
        // The returning signal of the current platform must not release an ambiguous candidate.
        if (current == null || current !in support) weakShared.retainAll(ambiguous)
        weakShared.removeAll(independent)
        return Evidence(scores, known, unknown, support, weakShared)
    }

    // A weak sector favouring the new station by at most 2:1 is ambiguous between the two platforms.
    private const val MAX_AMBIGUOUS_ODDS = 2.0
    private const val WITNESS_MIN_P = 0.5

    fun signalFactor(rsrp: Int?, config: EngineConfig): Double {
        if (!config.signalWeighting || rsrp == null) return 1.0
        val span = (config.signalFullDbm - config.signalWeakDbm).toDouble()
        return ((rsrp - config.signalWeakDbm) / span).coerceIn(config.signalMinFactor, 1.0)
    }
}
