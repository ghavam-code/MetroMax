package ir.metromax.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import ir.metromax.BuildExpiry
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.ThemeMode
import ir.metromax.model.AppLanguage
import ir.metromax.notify.Notifications
import ir.metromax.online.SyncWorker
import ir.metromax.profile.Invites
import ir.metromax.security.DeviceIntegrity
import ir.metromax.security.Risk
import ir.metromax.ui.components.ProvideReducedMotion
import ir.metromax.ui.theme.MetroTheme
import ir.metromax.update.Integrity

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    /** Counts every return to the app, so the device is checked again (developer options may have been switched off). */
    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                (application as ir.metromax.MetroApp).container.login.monitor()
            }
        }
        // A ride still being tracked when the trial ends is stopped.
        val genuine = Integrity.genuine(this)
        if (BuildExpiry.expired(this) || !genuine) vm.stopTracking()
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val mode =
                runCatching { ThemeMode.valueOf(settings.themeMode) }.getOrDefault(ThemeMode.SYSTEM)
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app's theme, not only the phone's.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                )
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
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
            MetroTheme(mode, AppLanguage.of(settings.language)) {
                when {
                    !genuine -> ExpiredScreen(tampered = true)
                    expired -> ExpiredScreen()
                    refused == null -> UnsafeDeviceScreen(checking = true)
                    refused!!.isNotEmpty() -> UnsafeDeviceScreen(checking = false)
                    opening -> OpeningScreen { opening = false }
                    else -> ProvideReducedMotion { MetroAppUi(vm) }
                }
            }
        }
        Notifications.createChannels(AppLocale.localized(this))
        readInvite(intent)
        // The intent that started the activity is read once, not again after a rotation.
        if (savedInstanceState == null) readPlace(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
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
        resumes++
        lifecycleScope.launch {
            val settings = vm.settings.value
            if (!settings.languageConfirmed) return@launch
            val override = AppLocale.systemOverride(this@MainActivity)
            if (override != null && override.tag != settings.language) {
                vm.setLanguage(override) { recreate -> if (recreate) recreate() }
                return@launch
            }
            val ui = AppLanguage.of(resources.configuration.locales[0].language)
            if (AppLanguage.of(settings.language) != ui) recreate()
        }
    }

    override fun onStop() {
        super.onStop()
        vm.applyLauncherIcon()
    }
}
