package ir.metromax.tracking

/** Measure monotonic gaps while allowing planned pauses between real scans. */
internal class RunTiming(private val start: Long) {
    private var last = start
    var samples = 0
        private set
    var longest = 0L
        private set
    var delayed = false
        private set

    /** Retain stalls after recovery while tolerating ordinary scheduling jitter. */
    fun sample(now: Long, expected: Long) {
        val gap = now - last
        longest = maxOf(longest, gap)
        if (gap > expected + GRACE_MS) delayed = true
        samples++
        last = now
    }

    fun duration(now: Long) = now - start

    private companion object {
        const val GRACE_MS = 5000L
    }
}
