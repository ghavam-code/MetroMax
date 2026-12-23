package ir.metromax.model

/**
 * LocaleManager read. [failed] is not an empty list: wrap and apply must not treat a
 * getter error as "the passenger cleared the per-app language".
 */
data class LocaleOverrideRead(
    val language: AppLanguage?,
    val failed: Boolean,
) {
    companion object {
        val EMPTY = LocaleOverrideRead(language = null, failed = false)
        val FAILED = LocaleOverrideRead(language = null, failed = true)
        val UNSUPPORTED = EMPTY

        fun of(language: AppLanguage) = LocaleOverrideRead(language, failed = false)
    }
}
