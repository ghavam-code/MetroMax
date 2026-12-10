package ir.metromax.online

/** A failed fetch keeps its previous timestamp. A backward clock change must not postpone synchronization. */
internal object SettingsFreshness {
    const val FOREGROUND_MS = 300_000L
    const val BACKGROUND_MS = 900_000L
    fun due(last: Long, now: Long): Boolean = last <= 0 || now < last || now - last >= FOREGROUND_MS
}
