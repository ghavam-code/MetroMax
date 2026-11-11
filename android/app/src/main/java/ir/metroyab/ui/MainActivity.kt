package ir.metroyab.ui

import ir.metroyab.BuildExpiry
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.data.settings.ThemeMode
import ir.metroyab.profile.Invites
import ir.metroyab.ui.theme.MetroTheme
import ir.metroyab.ui.components.ProvideReducedMotion
import ir.metroyab.update.Integrity

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A ride still being tracked when the trial ends is stopped.
        val genuine = Integrity.genuine(this)
        if (BuildExpiry.expired(this) || !genuine) vm.stopTracking()
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val mode = runCatching { ThemeMode.valueOf(settings.themeMode) }.getOrDefault(ThemeMode.SYSTEM)
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app's theme, not only the phone's.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            // Trial over: nothing but the update notice (checked at every start).
            val expired = remember { BuildExpiry.expired(this@MainActivity) }
            MetroTheme(mode) {
                if (!genuine) ExpiredScreen(tampered = true) else if (expired) ExpiredScreen() else ProvideReducedMotion(settings.lowPower) { MetroAppUi(vm) }
            }
        }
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
            Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme != "metroyab" }?.toString()
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        vm.offerLink(text)
    }

    /** metroyab://invite/CODE */
    private fun readInvite(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "metroyab" && uri.host == "invite") {
            uri.lastPathSegment?.takeIf(Invites::isCode)?.let { vm.pendingInvite.value = it.uppercase() }
        }
    }

    override fun onStop() {
        super.onStop()
        vm.applyLauncherIcon()
    }
}
