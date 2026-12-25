package ir.metromax.notify

/** Builds the offline clip sequence. Missing files are skipped; a wrong direction is never invented. */
internal object VoiceClips {
    fun of(
        stationId: Int,
        phrase: String?,
        towards: Int?,
        walkTo: Int?,
        exists: (String) -> Boolean,
    ): List<String> = buildList {
        phrase?.takeIf(exists)?.let { add(it) }
        if (exists("s$stationId")) add("s$stationId")
        if (walkTo != null && exists("s$walkTo") && exists("p_walk")) {
            add("p_walk")
            add("s$walkTo")
        }
        if (towards != null && exists("s$towards") && exists("p_towards")) {
            add("p_towards")
            add("s$towards")
        }
    }
}
