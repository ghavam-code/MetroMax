package ir.metromax.monitoring

/** At most one event per category per interval, without retaining exceptions or scheduling a timer. */
internal class ReportLimit {
    private val last = mutableMapOf<ErrorCategory, Long>()

    @Synchronized
    fun claim(category: ErrorCategory, error: Exception, now: Long): Boolean {
        if (error is java.util.concurrent.CancellationException || error is SecurityException ||
            error is java.io.IOException || error is InterruptedException) return false
        if (last[category]?.let { now - it < INTERVAL_MS } == true) return false
        last[category] = now
        return true
    }

    private companion object {
        const val INTERVAL_MS = 15 * 60 * 1000L
    }
}
