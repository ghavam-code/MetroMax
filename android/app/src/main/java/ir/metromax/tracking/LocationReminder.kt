package ir.metromax.tracking

/**
 * When to remind the person to turn the phone's location on during a ride. Android lets no app switch it on by itself,
 * so the reminder is a notice: the first [graceMs] after the switch went off (it may be a slip of the thumb), then every
 * [repeatMs] while it stays off. Pure, fed by the scan loop's clock, so it needs no timer and can be tested directly.
 */
class LocationReminder(
    private val graceMs: Long = GRACE_MS,
    private val repeatMs: Long = REPEAT_MS
) {
    private var offSince: Long? = null
    private var lastNotice: Long? = null

    /** One scan's look at the switch; true when the notice should be shown now. */
    fun onScan(locationOn: Boolean, nowMs: Long): Boolean {
        if (locationOn) {
            offSince = null
            lastNotice = null
            return false
        }
        val since = offSince ?: nowMs.also { offSince = it }
        if (nowMs - since < graceMs) return false
        val last = lastNotice
        if (last != null && nowMs - last < repeatMs) return false
        lastNotice = nowMs
        return true
    }

    companion object {
        const val GRACE_MS = 5_000L
        const val REPEAT_MS = 30_000L
    }
}
