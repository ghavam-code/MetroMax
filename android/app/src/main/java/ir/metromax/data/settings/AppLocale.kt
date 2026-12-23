package ir.metromax.data.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import ir.metromax.R
import ir.metromax.model.AppLanguage
import ir.metromax.model.LocaleLaunch
import ir.metromax.model.LocaleOverrideRead
import ir.metromax.model.MirrorCommit
import java.util.Locale
import kotlinx.coroutines.CancellationException

/**
 * Applies the confirmed app language. DataStore is the source of truth; this SharedPreferences
 * mirror exists only because [android.app.Application.attachBaseContext] cannot wait for DataStore.
 * On API 33+ the same choice is written to [LocaleManager] so the system per-app language matches.
 * [localized] builds a Context for one read; it does not change [Locale.getDefault].
 */
object AppLocale {
    private const val PREFS = "locale_apply"
    private const val KEY_LANGUAGE = "app_language"
    private const val KEY_CONFIRMED = "language_confirmed"

    @Volatile
    var current: AppLanguage = AppLanguage.Default
        private set

    @Volatile
    var unknownStation: String = ""
        private set

    @Volatile
    var unknownLine: String = ""
        private set

    @Volatile
    var unknownRoute: String = ""
        private set

    @Volatile
    var unknownCity: String = ""
        private set

    /** Last language whose mirror [android.content.SharedPreferences.Editor.commit] returned true. */
    @Volatile
    private var committedLanguage: String? = null

    @Volatile
    private var committedConfirmed: Boolean? = null

    fun wrap(base: Context): Context {
        val language = LocaleLaunch.wrapLanguage(
            confirmed = confirmed(base),
            mirror = AppLanguage.of(prefs(base).getString(KEY_LANGUAGE, AppLanguage.Default.tag)),
            systemOverride = wrapOverride(base),
        )
        current = language
        val wrapped = configurationContext(base, language)
        loadUnknowns(wrapped)
        return wrapped
    }

    fun read(context: Context): AppLanguage {
        val prefs = prefs(context)
        if (!prefs.getBoolean(KEY_CONFIRMED, false)) return AppLanguage.Default
        return AppLanguage.of(prefs.getString(KEY_LANGUAGE, AppLanguage.Default.tag))
    }

    fun confirmed(context: Context): Boolean = prefs(context).getBoolean(KEY_CONFIRMED, false)

    fun mirrorMatches(context: Context, language: AppLanguage, confirmed: Boolean): Boolean {
        val prefs = prefs(context)
        val mirror = AppLanguage.of(prefs.getString(KEY_LANGUAGE, AppLanguage.Default.tag))
        return !LocaleLaunch.mirrorNeedsWrite(
            language, confirmed, mirror, prefs.getBoolean(KEY_CONFIRMED, false)
        )
    }

    /**
     * Writes the mirror used at the next process start. Does not recreate any activity.
     * Memory values after a failed commit are not treated as a durable write.
     * A failed commit also invalidates the last successful values, so a later revert
     * still rewrites memory and disk.
     * Returns false when the disk write failed; [current] and the unknown-name strings stay as they were.
     */
    fun persist(context: Context, language: AppLanguage, confirmed: Boolean): Boolean {
        val prefs = prefs(context)
        val memoryLanguage = prefs.getString(KEY_LANGUAGE, null)
        val memoryConfirmed = if (prefs.contains(KEY_CONFIRMED)) prefs.getBoolean(KEY_CONFIRMED, false) else null
        if (MirrorCommit.needsWrite(
                language.tag,
                confirmed,
                committedLanguage,
                committedConfirmed,
                memoryLanguage,
                memoryConfirmed,
            )
        ) {
            val written = prefs.edit()
                .putString(KEY_LANGUAGE, language.tag)
                .putBoolean(KEY_CONFIRMED, confirmed)
                .commit()
            if (!written) {
                committedLanguage = null
                committedConfirmed = null
                return false
            }
            committedLanguage = language.tag
            committedConfirmed = confirmed
        }
        if (confirmed) current = language
        loadUnknowns(configurationContext(context.applicationContext ?: context, if (confirmed) language else AppLanguage.Default))
        return true
    }

    /**
     * Writes the per-app language. Returns true when the caller must recreate the activity:
     * before API 33 always, and on API 33+ only when the system list already matched so Android
     * will not recreate on its own.
     */
    fun applySystemLocales(context: Context, language: AppLanguage): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        try {
            val manager = localeManager(context) ?: throw LocaleManagerException()
            val wanted = LocaleList.forLanguageTags(language.tag)
            val already = manager.applicationLocales.toLanguageTags() == wanted.toLanguageTags()
            if (!already) {
                manager.applicationLocales = wanted
                if (manager.applicationLocales.toLanguageTags() != wanted.toLanguageTags()) {
                    throw LocaleManagerException()
                }
            }
            return already
        } catch (e: CancellationException) {
            throw e
        } catch (e: LocaleManagerException) {
            throw e
        } catch (e: Exception) {
            throw LocaleManagerException(e)
        }
    }

    /**
     * If the passenger changed the app language in Android settings, adopt that choice.
     * An empty system list means the override was cleared: keep the in-app confirmed language.
     * A failed read is reported separately so it is not treated as that empty list.
     */
    fun systemOverrideRead(context: Context): LocaleOverrideRead {
        if (Build.VERSION.SDK_INT < 33) return LocaleOverrideRead.UNSUPPORTED
        return try {
            val manager = localeManager(context) ?: return LocaleOverrideRead.FAILED
            val tags = manager.applicationLocales
            if (tags.isEmpty) LocaleOverrideRead.EMPTY
            else LocaleOverrideRead.of(AppLanguage.of(tags[0].language))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LocaleOverrideRead.FAILED
        }
    }

    /** Language from a successful non-empty read, otherwise null. Prefer [systemOverrideRead] to see failures. */
    fun systemOverride(context: Context): AppLanguage? {
        val read = systemOverrideRead(context)
        return if (read.failed) null else read.language
    }

    /**
     * The phone language, not the app override and not [Locale.getDefault] after [wrap].
     * API 33+: [LocaleManager.systemLocales]. Older APIs: the system resources locale list.
     */
    fun systemLanguageTag(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                val manager = localeManager(context)
                val locales = manager?.systemLocales
                if (locales != null && !locales.isEmpty) return locales[0].toLanguageTag()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Fall through to the system resources locale; do not crash composition.
            }
        }
        val configuration = Resources.getSystem().configuration
        return if (Build.VERSION.SDK_INT >= 24) configuration.locales[0].toLanguageTag()
        else {
            @Suppress("DEPRECATION")
            configuration.locale.toLanguageTag()
        }
    }

    fun localized(context: Context): Context {
        val app = context.applicationContext ?: context
        val language = LocaleLaunch.wrapLanguage(confirmed(app), read(app), wrapOverride(app))
        return configurationContext(app, language)
    }

    /** Failed reads fall back to the mirror so [wrap] cannot crash a cold start. */
    private fun wrapOverride(context: Context): AppLanguage? {
        val read = systemOverrideRead(context)
        return if (read.failed) null else read.language
    }

    private fun localeManager(context: Context): LocaleManager? {
        if (Build.VERSION.SDK_INT < 33) return null
        return context.getSystemService(LocaleManager::class.java)
    }

    private fun configurationContext(base: Context, language: AppLanguage): Context {
        val locale = Locale.forLanguageTag(language.tag)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    private fun loadUnknowns(context: Context) {
        unknownStation = context.getString(R.string.name_unknown_station)
        unknownLine = context.getString(R.string.name_unknown_line)
        unknownRoute = context.getString(R.string.name_unknown_route)
        unknownCity = context.getString(R.string.name_unknown_city)
    }

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
