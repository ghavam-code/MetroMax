package ir.metromax.model

/**
 * One-shot decision for the language keys. After [migrationDone] later setting writes must not
 * treat a fresh install as an old one. A missing [languageConfirmed] is not the same as false.
 */
object LanguageMigration {
    data class Input(
        val migrationDone: Boolean,
        val languageConfirmed: Boolean?,
        val languageTag: String?,
        val introDone: Boolean,
        val hasCity: Boolean,
        val hasTheme: Boolean,
        val hasDeviceLock: Boolean,
    )

    data class Result(
        val language: AppLanguage,
        val confirmed: Boolean,
        val markDone: Boolean,
    )

    fun decide(input: Input): Result {
        val stored = AppLanguage.of(input.languageTag)
        if (input.migrationDone) {
            return Result(stored, input.languageConfirmed == true, markDone = false)
        }
        if (input.languageConfirmed == true) {
            return Result(stored, confirmed = true, markDone = true)
        }
        if (input.languageConfirmed == false) {
            return Result(stored, confirmed = false, markDone = true)
        }
        val previous = input.introDone || input.hasCity || input.hasTheme || input.hasDeviceLock
        return if (previous) Result(AppLanguage.Default, confirmed = true, markDone = true)
        else Result(stored, confirmed = false, markDone = true)
    }
}
