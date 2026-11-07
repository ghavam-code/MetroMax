package ir.metroyab.ui.settings

import ir.metroyab.ui.components.PermissionNeed
import ir.metroyab.ui.components.rememberPermissionGate
import ir.metroyab.ui.theme.MetroYellow
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import ir.metroyab.ui.profile.ProBadge
import ir.metroyab.schedule.JalaliDate
import java.time.ZoneId
import java.time.Instant
import ir.metroyab.BuildExpiry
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
    val gate = rememberPermissionGate()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val deviceId by vm.deviceId.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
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

        SectionCard(stringResource(R.string.settings_group_stations)) {
            Text(stringResource(R.string.settings_group_stations_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Toggle(R.string.settings_heads_up, settings.arrivalHeadsUp) { v -> vm.updateSettings { it.copy(arrivalHeadsUp = v) } }
            Toggle(R.string.settings_vibrate, settings.arrivalVibrate) { v -> vm.updateSettings { it.copy(arrivalVibrate = v) } }
            Toggle(R.string.settings_sound, settings.arrivalSound) { v -> vm.updateSettings { it.copy(arrivalSound = v) } }
            if (settings.arrivalSound) StationSoundPicker(settings, vm)
            if (settings.arrivalSound || settings.arrivalSpeak) {
                Text(stringResource(R.string.settings_station_volume, persianDigits(settings.arrivalVolume)))
                Slider(
                    value = settings.arrivalVolume.toFloat(),
                    onValueChange = { v -> vm.updateSettings { it.copy(arrivalVolume = v.toInt()) } },
                    valueRange = 10f..100f, steps = 8,
                )
            }
            Toggle(R.string.settings_speak, settings.arrivalSpeak) { v -> vm.updateSettings { it.copy(arrivalSpeak = v) } }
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

        // Required by the MIT licence of the 3D icons and avatars.
        Text(stringResource(R.string.guide_icons_credit), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        VersionCard(vm.appVersion)
    }
}

/** Destination alarm: sound (ringtone or a music file), loudness, vibration, and a test button. */
@Composable
private fun AlarmSettings(settings: AppSettings, vm: MainViewModel) {
    val context = LocalContext.current
    val alarm = remember { DestinationAlarm(context.applicationContext) }
    val speaker = remember { ir.metroyab.notify.Speaker(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { alarm.stop(); speaker.release() } }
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
        Text(stringResource(R.string.settings_alarm_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Toggle(R.string.settings_heads_up, settings.alarmNotify) { v -> vm.updateSettings { it.copy(alarmNotify = v) } }
        Toggle(R.string.settings_alarm_vibrate, settings.alarmVibrate) { v -> vm.updateSettings { it.copy(alarmVibrate = v) } }
        Toggle(R.string.settings_speak, settings.alarmSpeak) { v -> vm.updateSettings { it.copy(alarmSpeak = v) } }
        Toggle(R.string.settings_alarm_sound, settings.alarmSound) { v -> vm.updateSettings { it.copy(alarmSound = v) } }
        if (settings.alarmSound) {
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
        }
        if (settings.alarmSound || settings.alarmSpeak) {
        Text(stringResource(R.string.settings_alarm_volume, persianDigits(settings.alarmVolume)))
        Slider(
            value = settings.alarmVolume.toFloat(),
            onValueChange = { v -> vm.updateSettings { it.copy(alarmVolume = v.toInt()) } },
            valueRange = 10f..100f, steps = 8,
        )
        }
        Button(onClick = { alarm.preview(settings) }) { Text(stringResource(R.string.settings_alarm_test)) }
        OutlinedButton(onClick = { speaker.say(60, ir.metroyab.notify.Speaker.Phrase.DESTINATION, volumePercent = settings.alarmVolume) }) {
            Text(stringResource(R.string.settings_voice_test))
        }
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

/** Version number, and for the trial build when it ends - at the foot of the settings. */
@Composable
private fun VersionCard(version: String) {
    val end = Instant.ofEpochMilli(BuildExpiry.EXPIRES_AT_MS).atZone(ZoneId.of("Asia/Tehran")).toLocalDate()
    SectionCard(stringResource(R.string.settings_version_card_title)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MetroYellow),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.DirectionsSubway, null, tint = Color.Black, modifier = Modifier.size(30.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_version, persianDigits(version)), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ProBadge(fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.settings_trial_until, persianDigits(JalaliDate.of(end).label())),
            style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.settings_trial_pro), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The station chime's sound: a ringtone or a music file; shown only while the chime is on. */
@Composable
private fun StationSoundPicker(settings: AppSettings, vm: MainViewModel) {
    val context = LocalContext.current
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
        vm.updateSettings { it.copy(arrivalSoundUri = uri?.toString()) }
    }
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        vm.updateSettings { it.copy(arrivalSoundUri = uri.toString()) }
    }
    val name = remember(settings.arrivalSoundUri) {
        val uri = settings.arrivalSoundUri?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull()
    }
    Text(stringResource(R.string.settings_alarm_current, name ?: stringResource(R.string.settings_alarm_default)),
        style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            ringtonePicker.launch(
                Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION or RingtoneManager.TYPE_RINGTONE)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, settings.arrivalSoundUri?.let(Uri::parse)),
            )
        }) { Text(stringResource(R.string.settings_alarm_pick_ringtone)) }
        OutlinedButton(onClick = { musicPicker.launch(arrayOf("audio/*")) }) { Text(stringResource(R.string.settings_alarm_pick_music)) }
    }
}
