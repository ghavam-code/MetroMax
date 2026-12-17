package ir.metromax.engine.detection

import ir.metromax.engine.CellKnowledge
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat

/** Only an exact, station-specific serving cell can anchor an underground decision. */
internal data class RadioEvidence(
    val id: Int?, val score: Int, val measuredAt: Long, val known: Int, val strongest: Int?,
    val specific: Int, val slots: Int
) {
    companion object {
        private const val MIN_SHARE = 0.75
        private const val MIN_MARGIN = 15
        private const val LTE_STRONG = -90
        private const val LEGACY_STRONG = -80
        private const val VERY_STRONG_DB = 10
        private const val MEDIUM_DB = 10
        private const val SUPPORT = 5

        /** Shared cells and neighbours can corroborate an anchor but cannot win alone. */
        fun read(scan: RadioSnapshot, knowledge: CellKnowledge): RadioEvidence {
            val scores = mutableMapOf<Int, Int>()
            val times = mutableMapOf<Int, Long>()
            val support = mutableMapOf<Int, Int>()
            val anchors = mutableMapOf<Int, MutableSet<ir.metromax.model.ServingKey>>()
            val slots = mutableMapOf<Int, MutableSet<Int>>()
            var known = 0
            var strongest: Int? = null
            for (cell in scan.cells.distinctBy { it.slot to (it.servingKey ?: it.neighborKey) }) {
                val age = cell.ageMs ?: 0L
                if (age !in 0..DetectionConfig.RECENT_MS) continue
                val matches = knowledge.stationsFor(cell)
                if (matches.isEmpty()) continue
                known++
                val db = cell.rsrp ?: continue
                strongest = maxOf(strongest ?: db, db)
                val strong = when (cell.rat) {
                    Rat.LTE, Rat.NR -> LTE_STRONG
                    Rat.GSM, Rat.WCDMA -> LEGACY_STRONG
                }
                if (db < strong - MEDIUM_DB) continue
                val hit = matches.maxByOrNull { it.p } ?: continue
                if (hit.p < MIN_SHARE) continue
                val id = hit.stationId
                support[id] = (support[id] ?: 0) + SUPPORT
                val key = cell.servingKey ?: continue
                if (knowledge.forServing(key).isEmpty()) continue
                slots.getOrPut(id) { mutableSetOf() }.add(cell.slot)
                if (matches.size == 1) anchors.getOrPut(id) { mutableSetOf() }.add(key)
                val strength = when {
                    db >= strong + VERY_STRONG_DB -> DetectionConfig.FULL
                    db >= strong -> DetectionConfig.STRONG
                    else -> DetectionConfig.MEDIUM
                }
                scores[id] = maxOf(scores[id] ?: 0, strength)
                times[id] = maxOf(times[id] ?: 0L, scan.timeMillis - age)
            }
            val ranked = scores.mapValues { (id, score) ->
                (score + support.getValue(id) - SUPPORT).coerceAtMost(DetectionConfig.FULL)
            }.entries.sortedByDescending { it.value }
            val best = ranked.firstOrNull()?.takeIf {
                it.value - (ranked.getOrNull(1)?.value ?: 0) >= MIN_MARGIN
            }
            return RadioEvidence(best?.key, best?.value ?: 0, times[best?.key] ?: 0L, known, strongest,
                anchors[best?.key]?.size ?: 0, slots[best?.key]?.size ?: 0)
        }
    }
}
