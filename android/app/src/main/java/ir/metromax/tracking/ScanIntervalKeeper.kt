package ir.metromax.tracking

/**
 * The wait between two scans: the user's interval, stretched by the [ScanPacer] while the metro is silent. It also
 * remembers the interval used last, so a change is reported once (for the ride log) and not on every scan.
 */
class ScanIntervalKeeper(private val pacer: ScanPacer = ScanPacer()) {
    private var lastMs = 0L

    /** The wait for the next scan; [onChange] is told the new interval in seconds when it differs from the last one. */
    fun next(baseMs: Long, silentMs: Long, onChange: (Double) -> Unit): Long {
        val interval = pacer.intervalMs(baseMs, silentMs)
        if (interval != lastMs) {
            if (lastMs != 0L) onChange(interval / 1000.0)
            lastMs = interval
        }
        return interval
    }

    fun reset() {
        lastMs = 0L
    }
}
