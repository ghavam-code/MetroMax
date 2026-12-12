package ir.metromax.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.ui.components.DeviceLock
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.rememberDeviceAuth
import ir.metromax.util.openSafely

/**
 * The app lock (owner, Dec 2026): when on, the wallet, the profile and what opens from it ask for the phone's own lock.
 * Turning it off asks too; a phone without a screen lock is sent to set one first.
 */
@Composable
internal fun DeviceLockCard(on: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val ask = rememberDeviceAuth()
    val title = stringResource(R.string.device_lock_prompt)
    var needsLock by remember { mutableStateOf(false) }
    SectionCard(stringResource(R.string.device_lock_title)) {
        Toggle(R.string.device_lock_toggle, on) { want ->
            when {
                want && !DeviceLock.available(context) -> {
                    needsLock = true
                    context.openSafely(Intent(Settings.ACTION_SECURITY_SETTINGS))
                }

                else -> ask(title) { onChange(want) }
            }
        }
        Text(
            stringResource(if (needsLock) R.string.device_lock_set_one else R.string.device_lock_hint),
            style = MaterialTheme.typography.bodySmall,
            color = if (needsLock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
