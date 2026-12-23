package ir.metromax.model

/**
 * A SharedPreferences memory match is not a durable write. Skip another commit
 * only after this process already recorded a successful commit of the same values.
 */
object MirrorCommit {
    fun needsWrite(
        wantedLanguage: String,
        wantedConfirmed: Boolean,
        committedLanguage: String?,
        committedConfirmed: Boolean?,
    ): Boolean = committedLanguage != wantedLanguage || committedConfirmed != wantedConfirmed
}
