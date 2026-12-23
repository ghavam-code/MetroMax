package ir.metromax.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.notify.Notifications
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits
import ir.metromax.util.openSafely
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Share the real alarm test with Settings so the guide tests the same channel. */
@Composable
internal fun WatchGuideScreen() {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(stringResource(R.string.watch_pair_title)) { Text(stringResource(R.string.watch_pair)) }
        SectionCard(stringResource(R.string.watch_apps_title)) { Text(stringResource(R.string.watch_apps)) }
        WatchSettings(guide = true)
    }
}

/** The companion app controls mirroring, so only the passenger can verify delivery. */
@Composable
internal fun WatchSettings(guide: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sent by remember { mutableStateOf<Boolean?>(null) }
    var remaining by remember { mutableStateOf(0) }
    SectionCard(stringResource(if (guide) R.string.watch_trip_title else R.string.watch_title)) {
        Text(stringResource(if (guide) R.string.watch_trip else R.string.watch_guide))
        Text(stringResource(R.string.watch_test_hint))
        Button(enabled = remaining == 0, onClick = {
            sent = null
            scope.launch {
                try {
                    // Let the companion see a locked phone before it evaluates the alert.
                    for (second in 10 downTo 1) {
                        remaining = second
                        delay(1_000L)
                    }
                    sent = withContext(Dispatchers.IO) { Notifications.testWatch(context) }
                } finally {
                    remaining = 0
                }
            }
        }) {
            Text(if (remaining > 0) pluralStringResource(
                R.plurals.watch_countdown,
                remaining,
                persianDigits(remaining),
            )
                else stringResource(R.string.watch_test))
        }
        sent?.let {
            Text(stringResource(if (it) R.string.watch_sent else R.string.watch_failed))
        }
        OutlinedButton(onClick = {
            context.openSafely(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }) { Text(stringResource(R.string.watch_channels)) }
    }
}
