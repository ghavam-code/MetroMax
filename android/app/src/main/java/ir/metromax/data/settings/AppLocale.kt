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
import java.util.Locale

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

    fun wrap(base: Context): Context {
        val language = LocaleLaunch.wrapLanguage(
            confirmed = confirmed(base),
            mirror = AppLanguage.of(prefs(base).getString(KEY_LANGUAGE, AppLanguage.Default.tag)),
            systemOverride = systemOverride(base),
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
     * Returns false when the disk write failed; [current] and the unknown-name strings stay as they were.
     */
    fun persist(context: Context, language: AppLanguage, confirmed: Boolean): Boolean {
        val prefs = prefs(context)
        val same = prefs.getString(KEY_LANGUAGE, null) == language.tag &&
            prefs.getBoolean(KEY_CONFIRMED, false) == confirmed
        if (!same) {
            val written = prefs.edit()
                .putString(KEY_LANGUAGE, language.tag)
                .putBoolean(KEY_CONFIRMED, confirmed)
                .commit()
            if (!written) return false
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
        val manager = context.getSystemService(LocaleManager::class.java) ?: return true
        val wanted = LocaleList.forLanguageTags(language.tag)
        val already = manager.applicationLocales.toLanguageTags() == wanted.toLanguageTags()
        if (!already) {
            manager.applicationLocales = wanted
            if (manager.applicationLocales.toLanguageTags() != wanted.toLanguageTags()) {
                throw IllegalStateException("locale manager")
            }
        }
        return already
    }

    /**
     * If the passenger changed the app language in Android settings, adopt that choice.
     * An empty system list means the override was cleared: keep the in-app confirmed language.
     */
    fun systemOverride(context: Context): AppLanguage? {
        if (Build.VERSION.SDK_INT < 33) return null
        val manager = context.getSystemService(LocaleManager::class.java) ?: return null
        val tags = manager.applicationLocales
        if (tags.isEmpty) return null
        return AppLanguage.of(tags[0].language)
    }

    /**
     * The phone language, not the app override and not [Locale.getDefault] after [wrap].
     * API 33+: [LocaleManager.systemLocales]. Older APIs: the system resources locale list.
     */
    fun systemLanguageTag(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val manager = context.getSystemService(LocaleManager::class.java)
            val locales = manager?.systemLocales
            if (locales != null && !locales.isEmpty) return locales[0].toLanguageTag()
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
        val language = LocaleLaunch.wrapLanguage(confirmed(app), read(app), systemOverride(app))
        return configurationContext(app, language)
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
