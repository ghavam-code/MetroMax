package ir.metromax.ui.profile

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ir.metromax.R

/** Require system confirmation for each visit. Android 9 and 10 use the legacy credential result. */
@Suppress("DEPRECATION")
@Composable
internal fun DeviceUnlock(open: () -> Unit) {
    val context = LocalContext.current
    val title = stringResource(R.string.profile_unlock)
    val system = context.getSystemService(KeyguardManager::class.java)
    var error by remember { mutableStateOf<String?>(null) }
    var signal by remember { mutableStateOf<CancellationSignal?>(null) }
    DisposableEffect(Unit) { onDispose { signal?.cancel() } }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) open()
    }
    ProfileRow(Icons.Default.Lock, R.string.profile_security) {
        error = null
        try {
            if (system?.isDeviceSecure != true) error = context.getString(R.string.profile_lock_required)
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cancel = CancellationSignal()
                signal = cancel
                BiometricPrompt.Builder(context).setTitle(title)
                    .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
                    .build().authenticate(cancel, context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (!cancel.isCanceled) open()
                        }
                        override fun onAuthenticationError(code: Int, message: CharSequence) {
                            error = message.toString()
                        }
                    })
            } else {
                val intent = system.createConfirmDeviceCredentialIntent(title, null)
                if (intent == null) error = title else legacy.launch(intent)
            }
        } catch (e: RuntimeException) {
            android.util.Log.w("DeviceUnlock", "System confirmation unavailable", e)
            error = title
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
