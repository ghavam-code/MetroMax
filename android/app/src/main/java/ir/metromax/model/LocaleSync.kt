package ir.metromax.model

/**
 * How DataStore, the attachBaseContext mirror and the Android per-app locale meet.
 * The system override is read before anything is written back to the system.
 */
object LocaleSync {
    data class Input(
        val confirmed: Boolean,
        val stored: AppLanguage,
        val systemOverride: AppLanguage?,
    )

    data class Result(
        val language: AppLanguage,
        val adoptOverride: Boolean,
        val writeSystemLocales: Boolean,
    )

    fun onStart(input: Input): Result {
        if (!input.confirmed) {
            return Result(input.stored, adoptOverride = false, writeSystemLocales = false)
        }
        val override = input.systemOverride
        if (override != null && override != input.stored) {
            return Result(override, adoptOverride = true, writeSystemLocales = false)
        }
        return Result(input.stored, adoptOverride = false, writeSystemLocales = false)
    }

    /** After the passenger confirms a language inside the app, the system list should match. */
    fun afterInAppChoice(language: AppLanguage): Result =
        Result(language, adoptOverride = false, writeSystemLocales = true)
}
