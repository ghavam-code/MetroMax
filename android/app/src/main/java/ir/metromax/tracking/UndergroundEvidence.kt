package ir.metromax.tracking

import ir.metromax.engine.EngineConfig

/** Require repeated confident fixes before suppressing road probes. Silence alone cannot show an exit. */
internal class UndergroundEvidence(private val config: EngineConfig = EngineConfig()) {
    private var last: Int? = null
    private var matches = 0
    private var misses = 0
    private var held = false

    fun reset() {
        last = null
        matches = 0
        misses = 0
        held = false
    }

    /** Only a named underground station counts. Repeated contradictory radio scans reopen road detection. */
    fun update(eligible: Boolean, station: Int?, confidence: Double, known: Int, unknown: Int): Boolean {
        if (!eligible) {
            reset()
            return false
        }
        val candidate = station?.takeIf { known > 0 && confidence >= config.arrivalMinProbability }
        matches = when {
            candidate == null -> 0
            candidate == last -> matches + 1
            else -> 1
        }
        last = candidate
        misses = if (candidate == null && known + unknown > 0) misses + 1 else 0
        held = GpsNeed.holdUnderground(
            held && misses < config.arrivalConfirmScans, eligible, false, false,
            matches >= config.arrivalConfirmScans,
        )
        return held
    }
}
