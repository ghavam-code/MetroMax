package ir.metromax.data.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import ir.metromax.model.AppLanguage
import java.util.Locale

/**
 * Applies the confirmed app language. DataStore is the source of truth; this SharedPreferences
 * mirror exists only because [android.app.Application.attachBaseContext] cannot wait for DataStore.
 * On API 33+ the same choice is written to [LocaleManager] so the system per-app language matches.
 */
object AppLocale {
    private const val PREFS = "locale_apply"
    private const val KEY_LANGUAGE = "app_language"
    private const val KEY_CONFIRMED = "language_confirmed"

    @Volatile
    var current: AppLanguage = AppLanguage.Default
        private set

    fun wrap(base: Context): Context {
        val language = read(base)
        current = language
        val locale = Locale.forLanguageTag(language.tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    fun read(context: Context): AppLanguage {
        val prefs = prefs(context)
        if (!prefs.getBoolean(KEY_CONFIRMED, false)) return AppLanguage.Default
        return AppLanguage.of(prefs.getString(KEY_LANGUAGE, AppLanguage.Default.tag))
    }

    fun confirmed(context: Context): Boolean = prefs(context).getBoolean(KEY_CONFIRMED, false)

    /** Writes the mirror used at the next process start. Does not recreate any activity. */
    fun persist(context: Context, language: AppLanguage, confirmed: Boolean) {
        prefs(context).edit()
            .putString(KEY_LANGUAGE, language.tag)
            .putBoolean(KEY_CONFIRMED, confirmed)
            .apply()
        if (confirmed) current = language
    }

    fun applySystemLocales(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT < 33) return
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        val wanted = LocaleList.forLanguageTags(language.tag)
        if (manager.applicationLocales.toLanguageTags() != wanted.toLanguageTags()) {
            manager.applicationLocales = wanted
        }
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

    fun localized(context: Context): Context = wrap(context.applicationContext ?: context)

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
