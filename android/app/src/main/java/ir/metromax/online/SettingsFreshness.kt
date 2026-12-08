package ir.metromax.online

/** A failed fetch keeps its previous timestamp. A backward clock change must not postpone synchronization. */
internal object SettingsFreshness {
    const val HOUR_MS = 3_600_000L
    fun due(last: Long, now: Long): Boolean = last <= 0 || now < last || now - last >= HOUR_MS
}
