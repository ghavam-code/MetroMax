package ir.metromax.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.notify.Notifications
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.openSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The companion app controls mirroring, so only the passenger can verify delivery. */
@Composable
internal fun WatchSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sent by remember { mutableStateOf<Boolean?>(null) }
    SectionCard(stringResource(R.string.watch_title)) {
        Text(stringResource(R.string.watch_guide))
        Button(onClick = {
            scope.launch {
                sent = withContext(Dispatchers.IO) { Notifications.testWatch(context) }
            }
        }) { Text(stringResource(R.string.watch_test)) }
        sent?.let {
            Text(stringResource(if (it) R.string.watch_sent else R.string.watch_failed))
        }
        OutlinedButton(onClick = {
            context.openSafely(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }) { Text(stringResource(R.string.watch_channels)) }
    }
}
