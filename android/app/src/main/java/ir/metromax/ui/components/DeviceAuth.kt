package ir.metromax.ui.components

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Asks for the phone's own lock (PIN, pattern, password or fingerprint) before a sensitive
 * step: paying, showing the balance, opening or closing one's shop. On a phone without a
 * screen lock the step simply runs (there is nothing to check against).
 * Returns `authorize(title) { onOk }`.
 */
@Composable
fun rememberDeviceAuth(): (String, () -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            if (r.resultCode == Activity.RESULT_OK) pending?.invoke()
            pending = null
        }
    return remember(launcher) {
        { title, onOk ->
            val intent = deviceCredentialIntent(context, title)
            if (intent == null) onOk() else {
                pending = onOk; launcher.launch(intent)
            }
        }
    }
}

/** The system's own screen-lock check titled [title], or null when the phone has no lock (nothing to ask). */
fun deviceCredentialIntent(context: Context, title: String): Intent? =
    ContextCompat.getSystemService(context, KeyguardManager::class.java)
        ?.takeIf { it.isDeviceSecure }
        ?.createConfirmDeviceCredentialIntent(title, null)
