package ir.metromax.update

import ir.metromax.BuildConfig
import ir.metromax.online.VersionReminder

internal object UpdatePolicy {
    const val PERIOD = 2L * 60 * 60 * 1000
    private const val BACKOFF = 60_000L
    val enabled get() = !BuildConfig.ADMIN_EDITION && !BuildConfig.DEBUG && BuildConfig.APPLICATION_ID == "ir.metromax"

    fun due(success: Long, attempt: Long, now: Long) =
        (success <= 0 || now < success || now - success >= PERIOD) &&
            (attempt <= 0 || now < attempt || now - attempt >= BACKOFF)

    fun newer(info: UpdateInfo) = info.official() && info.versionCode > BuildConfig.VERSION_CODE &&
        VersionReminder.below(BuildConfig.VERSION_NAME, info.versionName)
}
