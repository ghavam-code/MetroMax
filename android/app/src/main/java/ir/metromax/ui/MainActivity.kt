package ir.metromax.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import ir.metromax.BuildExpiry
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.ThemeMode
import ir.metromax.model.AppLanguage
import ir.metromax.model.LanguageApply
import ir.metromax.notify.Notifications
import ir.metromax.online.SyncWorker
import ir.metromax.profile.Invites
import ir.metromax.security.DeviceIntegrity
import ir.metromax.security.Risk
import ir.metromax.ui.components.ProvideReducedMotion
import ir.metromax.ui.theme.MetroTheme
import ir.metromax.update.Integrity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import ir.metromax.MetroApp
import ir.metromax.R

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    /** Counts every return to the app, so the device is checked again (developer options may have been switched off). */
    private var resumes by mutableIntStateOf(0)
    private var aligningLanguage = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        paintWindowBackground()
        // Language rebuild: skip the default window animation so the cover is not followed by a flash.
        if (vm.languageSaving.value) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                (application as MetroApp).container.login.monitor()
            }
        }
        // A ride still being tracked when the trial ends is stopped.
        val genuine = Integrity.genuine(this)
        if (BuildExpiry.expired(this) || !genuine) vm.stopTracking()
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val languageReady by vm.languageReady.collectAsStateWithLifecycle()
            val languageSaving by vm.languageSaving.collectAsStateWithLifecycle()
            val languageTarget by vm.languageTarget.collectAsStateWithLifecycle()
            // Until migration finishes, direction follows wrap (confirmed override or the mirror),
            // not the default AppSettings() whose language is still Persian and unconfirmed.
            // While a switch is in flight, keep this activity's current language so the cover
            // is not drawn over a half-flipped layout.
            val uiLanguage = AppLanguage.of(resources.configuration.locales[0].language)
            val language = when {
                languageSaving -> uiLanguage
                languageReady && settings.languageConfirmed -> AppLanguage.of(settings.language)
                else -> AppLocale.current
            }
            val mode =
                runCatching { ThemeMode.valueOf(settings.themeMode) }.getOrDefault(ThemeMode.SYSTEM)
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app's theme, not only the phone's.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(
                    Color.TRANSPARENT,
                    Color.TRANSPARENT
                )
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                paintWindowBackground(dark)
                onDispose {}
            }
            // Trial over: nothing but the update notice (checked at every start).
            val expired = remember { BuildExpiry.expired(this@MainActivity) }
            // null = still being checked (only when a switch is on): nothing of the app shows until the answer.
            val refused by produceState<Set<Risk>?>(
                if (DeviceIntegrity.policy.active) null else emptySet(),
                resumes
            ) {
                value = DeviceIntegrity.refusing(applicationContext)
            }
            var opening by androidx.compose.runtime.saveable.rememberSaveable {
                mutableStateOf(savedInstanceState == null)
            }
            LaunchedEffect(languageSaving) {
                if (languageSaving) opening = false
            }
            LaunchedEffect(
                languageSaving, languageTarget, languageReady, settings.language, settings.languageConfirmed
            ) {
                val wanted = languageTarget ?: return@LaunchedEffect
                if (!languageSaving || !languageReady || !settings.languageConfirmed) return@LaunchedEffect
                if (AppLanguage.of(settings.language) != wanted) return@LaunchedEffect
                val ui = AppLanguage.of(resources.configuration.locales[0].language)
                if (wanted == ui) {
                    withFrameNanos { }
                    vm.finishLanguageSwitch()
                } else {
                    delay(LANGUAGE_RECREATE_WAIT_MS)
                    if (vm.languageSaving.value &&
                        AppLanguage.of(resources.configuration.locales[0].language) != wanted &&
                        !aligningLanguage
                    ) {
                        aligningLanguage = true
                        recreateForLanguage()
                    }
                }
            }
            MetroTheme(mode, language) {
                Box(Modifier.fillMaxSize()) {
                    when {
                        !genuine -> ExpiredScreen(tampered = true)
                        expired -> ExpiredScreen()
                        refused == null -> UnsafeDeviceScreen(checking = true)
                        refused!!.isNotEmpty() -> UnsafeDeviceScreen(checking = false)
                        opening && !languageSaving -> OpeningScreen { opening = false }
                        else -> ProvideReducedMotion { MetroAppUi(vm) }
                    }
                    if (languageSaving) LanguageSwitchCover()
                }
            }
        }
        Notifications.createChannels(AppLocale.localized(this))
        readInvite(intent)
        // The intent that started the activity is read once, not again after a rotation.
        if (savedInstanceState == null && intent.action == ir.metromax.update.UpdateFeed.ACTION)
            (application as ir.metromax.MetroApp).updates.dialog.value = true
        if (savedInstanceState == null) readPlace(intent)
        alignLanguage()
    }

    /**
     * After migration, keep resources and direction on the confirmed language. Recreate only when
     * this activity's configuration still shows another language.
     */
    private fun alignLanguage() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(vm.languageReady, vm.settings, vm.languageSaving) { ready, settings, saving ->
                    Triple(ready, settings, saving)
                }.collect { (ready, settings, saving) ->
                        if (!ready || !settings.languageConfirmed || saving) return@collect
                        val stored = AppLanguage.of(settings.language)
                        val read = AppLocale.systemOverrideRead(this@MainActivity)
                        // Unfinished in-app apply: do not adopt a stale system list as a Settings change.
                        if (settings.languageApplyPending) return@collect
                        val override = if (read.failed) null else read.language
                        if (override != null &&
                            LanguageApply.adoptSystemOverride(false, stored, override, read.failed)
                        ) {
                            vm.setLanguage(override) { recreate -> if (recreate) recreateForLanguage() }
                            return@collect
                        }
                        val ui = AppLanguage.of(resources.configuration.locales[0].language)
                        if (AppLanguage.of(settings.language) != ui && !aligningLanguage) {
                            aligningLanguage = true
                            recreateForLanguage()
                        }
                    }
            }
        }
    }

    /** Rebuilds this activity for a language change without the default transition animation. */
    internal fun recreateForLanguage() {
        paintWindowBackground()
        recreate()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    /** Fills the window with the theme colour so a recreate does not flash the system black. */
    private fun paintWindowBackground(dark: Boolean? = null) {
        val colour = when (dark) {
            true -> NIGHT_WINDOW
            false -> DAY_WINDOW
            null -> ContextCompat.getColor(this, R.color.window_background)
        }
        window.setBackgroundDrawable(ColorDrawable(colour))
        window.decorView.setBackgroundColor(colour)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ir.metromax.update.UpdateFeed.ACTION) (application as ir.metromax.MetroApp).updates.dialog.value = true
        readInvite(intent)
        readPlace(intent)
    }

    /** A place another app opened or shared with us (map links, geo: points, shared text). */
    private fun readPlace(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme != "metromax" }?.toString()
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        vm.offerLink(text)
    }

    /** metromax://invite/CODE */
    private fun readInvite(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "metromax" && uri.host == "invite") {
            uri.lastPathSegment?.takeIf(Invites::isCode)
                ?.let { vm.pendingInvite.value = it.uppercase() }
        }
    }

    override fun onStart() {
        super.onStart()
        // What changed on the server (settings, points, verification, Pro) comes in when the app is opened, even where the
        // phone kills background work (Honor).
        SyncWorker.onForeground(this)
    }

    override fun onResume() {
        super.onResume()
        (application as ir.metromax.MetroApp).updates.resume()
        resumes++
    }

    override fun onStop() {
        super.onStop()
        vm.applyLauncherIcon()
    }

    companion object {
        /** If the system does not rebuild the activity after a language write, do it ourselves. */
        private const val LANGUAGE_RECREATE_WAIT_MS = 1_200L
        private const val DAY_WINDOW = 0xFFF6F5F1.toInt()
        private const val NIGHT_WINDOW = 0xFF0E0E0E.toInt()
    }
}
