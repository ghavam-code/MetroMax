package ir.metromax.ui.components

import android.app.KeyguardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ir.metromax.R

/** The phone's own screen lock (PIN, pattern, password or fingerprint); asking for it: [rememberDeviceAuth]. */
object DeviceLock {
    /** The phone has a screen lock: without one there is nothing to ask for. */
    fun available(context: Context): Boolean =
        ContextCompat.getSystemService(context, KeyguardManager::class.java)?.isDeviceSecure == true
}

/** Shown in place of a private section until the phone's lock is passed; it asks once by itself. */
@Composable
fun DeviceLockedPage(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    CenteredPage(
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Icon(
            Icons.Default.Lock,
            null,
            Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            stringResource(R.string.device_lock_locked),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Button(onClick = onUnlock) {
            Text(
                stringResource(R.string.device_lock_open),
                textAlign = TextAlign.Center
            )
        }
    }
}
