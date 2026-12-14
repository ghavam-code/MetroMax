package ir.metromax.ui.profile

import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.tracking.RunHealth
import ir.metromax.tracking.TrackingService
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.permissions.rememberResumeTick
import ir.metromax.util.*

/** Separate measurable Android limits from vendor switches that only the owner can verify. */
@Composable
internal fun HealthCard() {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val result by RunHealth.state.collectAsState()
    val manual by RunHealth.confirmed.collectAsState()
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(tick) { RunHealth.restore(context) }
    val running = result.status == "running"
    val missing = remember(tick) {
        listOf(Access.LOCATION, Access.NOTIFICATIONS, Access.BATTERY).firstOrNull { !it.granted(context) }
    }
    SectionCard(stringResource(R.string.health_title)) {
        if (missing != null || Permissions.isBackgroundRestricted(context)) {
            Text(stringResource(missing?.label ?: R.string.perm_background_restricted))
            TextButton(onClick = {
                context.openSafely(missing?.screen(context) ?: Permissions.appSettingsIntent(context))
            }) { Text(stringResource(R.string.perm_fix)) }
        } else Text(stringResource(R.string.health_ready))
        if (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true)
            Text(stringResource(R.string.health_saver))
        if (result.status.isNotEmpty()) {
            Text(stringResource(if (result.check) R.string.health_check else R.string.health_trip))
            val label = when (result.status) {
                "ok" -> R.string.health_ok
                "gap" -> R.string.health_gap
                "running" -> R.string.health_running
                else -> R.string.health_interrupt
            }
            Text(stringResource(R.string.health_info, stringResource(label), result.seconds, result.gap, result.dark))
        }
        Text(stringResource(R.string.health_help), style = MaterialTheme.typography.bodySmall)
        if (failed) Text(stringResource(R.string.health_fail))
        Button(enabled = if (running) result.check else missing == null || missing == Access.BATTERY,
            onClick = {
                try {
                    val intent = Intent(context, TrackingService::class.java)
                    if (running) context.startService(intent.setAction(RunHealth.CANCEL))
                    else context.startForegroundService(intent.setAction(RunHealth.CHECK))
                    failed = false
                } catch (e: RuntimeException) {
                    Log.w("HealthCard", "service unavailable", e)
                    failed = true
                }
            }) { Text(stringResource(if (running && result.check) R.string.health_stop else R.string.health_start)) }
        val guide = when (Build.MANUFACTURER.lowercase()) {
            "honor", "huawei" -> R.string.health_honor
            "xiaomi", "poco", "redmi" -> R.string.health_mi
            "samsung" -> R.string.health_samsung
            else -> R.string.health_other
        }
        Text(stringResource(if (manual && result.status != "gap") R.string.health_manual else guide))
        TextButton(onClick = {
            context.openSafely(Permissions.oemBackgroundIntent(context) ?: Permissions.appSettingsIntent(context))
        }) { Text(stringResource(R.string.health_settings)) }
        if (!manual) TextButton(onClick = { RunHealth.confirm(context) }) {
            Text(stringResource(R.string.health_confirm))
        }
    }
}
