package ir.metromax.model

/**
 * Retry must reuse the last requested language, not the language still stored after a
 * DataStore write that never happened.
 */
object LanguageRetry {
    fun target(failed: AppLanguage?, stored: AppLanguage): AppLanguage = failed ?: stored
}
