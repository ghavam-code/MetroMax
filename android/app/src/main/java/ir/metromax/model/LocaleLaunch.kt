package ir.metromax.model

/**
 * Language for [android.app.Application.attachBaseContext]: before confirmation the default
 * stays Persian; after confirmation a non-empty Android per-app override wins over the mirror.
 */
object LocaleLaunch {
    fun wrapLanguage(
        confirmed: Boolean,
        mirror: AppLanguage,
        systemOverride: AppLanguage?,
    ): AppLanguage {
        if (!confirmed) return AppLanguage.Default
        return systemOverride ?: mirror
    }

    fun mirrorNeedsWrite(
        storedLanguage: AppLanguage,
        storedConfirmed: Boolean,
        mirrorLanguage: AppLanguage,
        mirrorConfirmed: Boolean,
    ): Boolean = storedLanguage != mirrorLanguage || storedConfirmed != mirrorConfirmed
}
