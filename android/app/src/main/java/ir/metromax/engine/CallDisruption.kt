package ir.metromax.engine

import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat

/**
 * A phone call on a trip (owner, Dec 2026): on most phones a call takes every SIM off 4G (the calling one falls back
 * to 3G/2G, the other one stops listening), and the stations are then hard to tell. When the phone is in a call and no
 * SIM has had a fresh 4G reading for [scansBeforeWarning] scans in a row, the person is told once per call to watch the
 * stations themselves; meanwhile, and for [quietAfterMs] after the call, the "overdue" warning is held back (it was
 * the call, not a wrong train). Pure: the service gives it the call state and the scan.
 */
class CallDisruption(
    private val scansBeforeWarning: Int = 3,
    private val quietAfterMs: Long = 60_000L,
    /** A 4G reading older than this is the modem's memory, not the network now. */
    private val freshMs: Long = 10_000L,
) {
    private var inCall = false
    private var withoutFresh4g = 0
    private var warned = false
    private var endedAt = Long.MIN_VALUE / 2

    /** What this scan means: [warn] once per disturbed call. */
    data class Verdict(val warn: Boolean, val quiet: Boolean)

    /** [call]: the phone state says a call is going on (null: unknown, no access: treated as no call). */
    fun onScan(call: Boolean?, snapshot: RadioSnapshot, now: Long): Verdict {
        val calling = call == true
        if (!calling && inCall) endedAt = now
        if (calling && !inCall) {
            warned = false; withoutFresh4g = 0
        }
        inCall = calling
        var warn = false
        if (calling) {
            withoutFresh4g = if (hasFresh4g(snapshot)) 0 else withoutFresh4g + 1
            if (!warned && withoutFresh4g >= scansBeforeWarning) {
                warned = true; warn = true
            }
        }
        return Verdict(warn, quiet = calling || now - endedAt < quietAfterMs)
    }

    /**
     * In a call and no SIM has had fresh 4G for [scansBeforeWarning] scans: the stations ahead may be placed by the
     * GPS meanwhile ([CallGpsFallback]). False again as soon as fresh 4G is back or the call ends.
     */
    val disrupted: Boolean get() = inCall && withoutFresh4g >= scansBeforeWarning

    /** True while the "overdue" warning is to be held back (in a call, or just after one). */
    fun quiet(now: Long): Boolean = inCall || now - endedAt < quietAfterMs

    fun reset() {
        inCall = false; withoutFresh4g = 0; warned = false; endedAt = Long.MIN_VALUE / 2
    }

    internal fun hasFresh4g(snapshot: RadioSnapshot): Boolean =
        snapshot.serving.any { it.rat == Rat.LTE && (it.ageMs == null || it.ageMs <= freshMs) }
}
