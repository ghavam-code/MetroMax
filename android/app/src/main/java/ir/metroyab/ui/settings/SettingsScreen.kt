package ir.metroyab.ui.settings

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.data.settings.ThemeMode
import ir.metroyab.notify.DestinationAlarm
import ir.metroyab.notify.Notifications
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.PermissionsPanel
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.format.persianDigits
import java.io.File

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val deviceId by vm.deviceId.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val stats by vm.journalStats.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(stringResource(R.string.settings_device)) {
            val id = deviceId.orEmpty()
            Row(verticalAlignment = Alignment.CenterVertically) {
                SelectionContainer(Modifier.weight(1f)) {
                    Text(id, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { context.copy(id) }) { Text(stringResource(R.string.settings_copy)) }
            }
            Text(
                stringResource(R.string.settings_device_hint, id.take(8)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        PermissionsPanel(
            showAll = true,
            oemConfirmed = settings.oemBackgroundConfirmed,
            onOemConfirmed = { v -> vm.updateSettings { it.copy(oemBackgroundConfirmed = v) } },
        )

        SectionCard(stringResource(R.string.settings_tracking)) {
            Text(stringResource(R.string.settings_scan_interval, persianDigits(settings.scanIntervalSeconds)))
            Slider(
                value = settings.scanIntervalSeconds.toFloat(),
                onValueChange = { v -> vm.updateSettings { it.copy(scanIntervalSeconds = v.toInt()) } },
                valueRange = 2f..10f, steps = 7,
            )
            Toggle(R.string.settings_heads_up, settings.arrivalHeadsUp) { v -> vm.updateSettings { it.copy(arrivalHeadsUp = v) } }
            Toggle(R.string.settings_vibrate, settings.arrivalVibrate) { v -> vm.updateSettings { it.copy(arrivalVibrate = v) } }
            Toggle(R.string.settings_overlay, settings.arrivalOverlay) { v -> vm.updateSettings { it.copy(arrivalOverlay = v) } }
            Toggle(R.string.settings_record_trips, settings.recordTrips) { v -> vm.updateSettings { it.copy(recordTrips = v) } }
        }

        AlarmSettings(settings, vm)

        SectionCard(stringResource(R.string.settings_theme)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.themeMode == mode.name,
                        onClick = { vm.updateSettings { it.copy(themeMode = mode.name) } },
                        label = {
                            Text(stringResource(when (mode) {
                                ThemeMode.SYSTEM -> R.string.settings_theme_system
                                ThemeMode.LIGHT -> R.string.settings_theme_light
                                ThemeMode.DARK -> R.string.settings_theme_dark
                            }))
                        },
                    )
                }
            }
            Toggle(R.string.settings_low_power, settings.lowPower) { v -> vm.updateSettings { it.copy(lowPower = v) } }
            Text(stringResource(R.string.settings_low_power_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionCard(stringResource(R.string.settings_data)) {
            reference?.let { ref ->
                Text(
                    stringResource(
                        R.string.settings_reference,
                        persianDigits(ref.network.stations.size),
                        persianDigits(ref.knowledge.servingCellCount),
                        ref.dataVersion ?: "—",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            stats?.let {
                Text(
                    stringResource(R.string.settings_journal, persianDigits(it.sessions),
                        persianDigits(it.unexportedSessions), persianDigits(it.scans)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(onClick = vm::export, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(R.string.settings_export))
            }
            OutlinedButton(onClick = vm::deleteExported, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_delete_exported))
            }
        }

        // Required by the MIT licence of the 3D icons and avatars.
        Text(stringResource(R.string.guide_icons_credit), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(R.string.settings_version, vm.appVersion),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Destination alarm: sound (ringtone or a music file), loudness, vibration, and a test button. */
@Composable
private fun AlarmSettings(settings: AppSettings, vm: MainViewModel) {
    val context = LocalContext.current
    val alarm = remember { DestinationAlarm(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { alarm.stop() } }
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
        vm.updateSettings { it.copy(alarmSoundUri = uri?.toString()) }
    }
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Keep reading the file after a reboot, when the alarm actually rings.
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        vm.updateSettings { it.copy(alarmSoundUri = uri.toString()) }
    }
    val soundName = remember(settings.alarmSoundUri) {
        val uri = settings.alarmSoundUri?.let(Uri::parse) ?: Notifications.defaultAlarmUri()
        runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull()
    }

    SectionCard(stringResource(R.string.settings_alarm)) {
        Toggle(R.string.settings_alarm_sound, settings.alarmSound) { v -> vm.updateSettings { it.copy(alarmSound = v) } }
        Text(
            stringResource(R.string.settings_alarm_current, soundName ?: stringResource(R.string.settings_alarm_default)),
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                ringtonePicker.launch(
                    Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Notifications.defaultAlarmUri())
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, settings.alarmSoundUri?.let(Uri::parse)),
                )
            }) { Text(stringResource(R.string.settings_alarm_pick_ringtone)) }
            OutlinedButton(onClick = { musicPicker.launch(arrayOf("audio/*")) }) {
                Text(stringResource(R.string.settings_alarm_pick_music))
            }
        }
        Text(stringResource(R.string.settings_alarm_volume, persianDigits(settings.alarmVolume)))
        Slider(
            value = settings.alarmVolume.toFloat(),
            onValueChange = { v -> vm.updateSettings { it.copy(alarmVolume = v.toInt()) } },
            valueRange = 10f..100f,
        )
        Toggle(R.string.settings_alarm_vibrate, settings.alarmVibrate) { v -> vm.updateSettings { it.copy(alarmVibrate = v) } }
        Button(onClick = { alarm.preview(settings) }) { Text(stringResource(R.string.settings_alarm_test)) }
    }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun Context.copy(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("device id", text))
    Toast.makeText(this, getString(R.string.settings_copied), Toast.LENGTH_SHORT).show()
}

/** Opens the share sheet for an exported journal file (Telegram, e-mail, Drive, …). */
fun shareExport(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/json")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.share_export)))
}
