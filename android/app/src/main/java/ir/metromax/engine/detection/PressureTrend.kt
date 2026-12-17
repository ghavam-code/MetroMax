package ir.metromax.engine.detection

/** A sustained rise in pressure can support an entrance descent, but never names a station. */
internal class PressureTrend {
    private val samples = ArrayDeque<Pair<Long, Float>>()

    /** Bound the history and ignore outliers or missing sensors. */
    fun observe(now: Long, pressure: Float?): Boolean {
        while (samples.isNotEmpty() && now - samples.first().first !in 0..WINDOW_MS) samples.removeFirst()
        if (pressure == null || pressure !in MIN_HPA..MAX_HPA) return false
        samples.addLast(now to pressure)
        val first = samples.first()
        return samples.size >= MIN_READINGS && now - first.first >= MIN_MS &&
            pressure - first.second in MIN_RISE..MAX_RISE
    }

    private companion object {
        const val WINDOW_MS = 60_000L
        const val MIN_MS = 9_000L
        const val MIN_READINGS = 4
        const val MIN_HPA = 300f
        const val MAX_HPA = 1_100f
        const val MIN_RISE = 0.8f
        const val MAX_RISE = 5f
    }
}
