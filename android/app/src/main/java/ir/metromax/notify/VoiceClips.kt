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
        val station = "s${stationAudio(stationId)}"
        if (exists(station)) add(station)
        val walkToClip = walkTo?.let { "s${stationAudio(it)}" }
        if (walkToClip != null && exists(walkToClip) && exists("p_walk")) {
            add("p_walk")
            add(walkToClip)
        }
        val towardsClip = towards?.let { "s${stationAudio(it)}" }
        if (towardsClip != null && exists(towardsClip) && exists("p_towards")) {
            add("p_towards")
            add(towardsClip)
        }
    }
}
