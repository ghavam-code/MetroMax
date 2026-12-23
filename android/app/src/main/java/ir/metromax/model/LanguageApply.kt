package ir.metromax.model

/**
 * Whether a confirmed language is fully on the phone: DataStore, the attachBaseContext
 * mirror, and on API 33+ the per-app LocaleManager list. A pending in-app apply is never
 * complete, so a stale system override is not treated as a Settings change.
 */
object LanguageApply {
    data class State(
        val stored: AppLanguage,
        val confirmed: Boolean,
        val mirrorMatches: Boolean,
        val systemOverride: AppLanguage?,
        val checksSystemLocales: Boolean,
        val pending: Boolean,
        val systemReadFailed: Boolean = false,
    )

    fun complete(state: State): Boolean {
        if (!state.confirmed || state.pending || !state.mirrorMatches) return false
        if (!state.checksSystemLocales) return true
        if (state.systemReadFailed) return false
        val override = state.systemOverride ?: return true
        return override == state.stored
    }

    /** Same confirmed language already applied: no extra save and no recreate. */
    fun skipRedundantChoice(requested: AppLanguage, firstRun: Boolean, state: State): Boolean =
        !firstRun && state.confirmed && state.stored == requested && complete(state)

    /**
     * A non-empty system list that differs from DataStore is an Android Settings change
     * only when no in-app apply is still unfinished.
     */
    fun adoptSystemOverride(
        pending: Boolean,
        stored: AppLanguage,
        systemOverride: AppLanguage?,
        systemReadFailed: Boolean = false,
    ): Boolean {
        if (pending || systemReadFailed) return false
        return systemOverride != null && systemOverride != stored
    }

    /**
     * Fresh-install page stays until confirmation and the apply both finish. A later
     * settings failure keeps [introDone] and uses the settings retry instead.
     */
    fun showFirstRunPage(confirmed: Boolean, pending: Boolean, introDone: Boolean): Boolean =
        !confirmed || (pending && !introDone)
}
