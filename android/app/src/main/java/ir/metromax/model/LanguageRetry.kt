package ir.metromax.model

/**
 * Settings retry must reuse the last requested language, not the language still stored
 * after a DataStore write that never happened. The first-run page applies the visible chip.
 */
object LanguageRetry {
    fun target(failed: AppLanguage?, stored: AppLanguage): AppLanguage = failed ?: stored
}
