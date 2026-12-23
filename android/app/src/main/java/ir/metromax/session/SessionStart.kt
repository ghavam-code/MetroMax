package ir.metromax.session

import kotlinx.coroutines.CancellationException

/**
 * Session start order: language migration first, then the stable device id. A language-apply
 * failure after DataStore succeeded must not skip the id; a real DataStore failure still does.
 */
object SessionStart {
    suspend fun loadDeviceId(
        migrate: suspend () -> Unit,
        deviceId: suspend () -> String,
        languageApplyFailure: (Throwable) -> Boolean,
        onLanguageApplyFailure: (Throwable) -> Unit,
    ): String {
        try {
            migrate()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!languageApplyFailure(e)) throw e
            onLanguageApplyFailure(e)
        }
        return deviceId()
    }
}
