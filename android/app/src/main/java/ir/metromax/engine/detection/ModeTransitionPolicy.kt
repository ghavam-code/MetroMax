package ir.metromax.engine.detection

/** Duplicate modem timestamps, long gaps and changes of candidate break confirmation. */
internal class ModeTransitionPolicy {
    private var station: Int? = null
    private var first = 0L
    private var last = 0L
    private var required = 0L

    fun clear() { station = null }

    /** The weakest sample in this run sets the minimum dwell. */
    fun accepts(id: Int, at: Long, score: Int): Boolean {
        val duration = when {
            score >= DetectionConfig.FULL -> DetectionConfig.VERY_STRONG_MS
            score >= DetectionConfig.STRONG -> DetectionConfig.STRONG_MS
            else -> DetectionConfig.NORMAL_MS
        }
        if (id != station || at - last !in 0..DetectionConfig.RECENT_MS) {
            station = id
            first = at
            required = duration
        }
        required = maxOf(required, duration)
        last = at
        return last - first >= required
    }
}
