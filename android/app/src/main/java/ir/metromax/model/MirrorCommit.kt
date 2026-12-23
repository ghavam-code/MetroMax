package ir.metromax.model

/**
 * A SharedPreferences memory match is not a durable write. Skip another commit
 * only after this process recorded a successful commit of the same values and
 * memory still holds those values. A failed commit leaves memory dirty.
 */
object MirrorCommit {
    fun needsWrite(
        wantedLanguage: String,
        wantedConfirmed: Boolean,
        committedLanguage: String?,
        committedConfirmed: Boolean?,
        memoryLanguage: String?,
        memoryConfirmed: Boolean?,
    ): Boolean =
        committedLanguage != wantedLanguage ||
            committedConfirmed != wantedConfirmed ||
            memoryLanguage != wantedLanguage ||
            memoryConfirmed != wantedConfirmed
}
