package ir.metromax.ui.settings

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.IntentCompat
import ir.metromax.R
import ir.metromax.data.settings.AppSettings
import ir.metromax.notify.AlarmScreenArgs
import ir.metromax.notify.AppTargets
import ir.metromax.notify.DestinationAlarm
import ir.metromax.notify.Notifications
import ir.metromax.notify.Speaker
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits

/** Destination alarm: sound (ringtone or a music file), loudness, vibration, and a test button. */
@Composable
internal fun AlarmSettings(settings: AppSettings, vm: MainViewModel) {
    val context = LocalContext.current
    val alarm = remember { DestinationAlarm(context.applicationContext) }
    val speaker = remember { Speaker(context.applicationContext) }
    val resources = LocalResources.current
    // Leaving the screen ends a test sound or voice that is still playing.
    DisposableEffect(Unit) { onDispose { alarm.stop(); speaker.release() } }
    DisposableEffect(Unit) { onDispose { alarm.stop(); speaker.release() } }
    val ringtonePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
            val uri = result.data?.let {
                IntentCompat.getParcelableExtra(
                    it,
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    Uri::class.java
                )
            }
            vm.updateSettings { it.copy(alarmSoundUri = uri?.toString()) }
        }
    val musicPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            // Keep reading the file after a reboot, when the alarm actually rings.
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.updateSettings { it.copy(alarmSoundUri = uri.toString()) }
        }
    val soundName = remember(settings.alarmSoundUri) {
        val uri = settings.alarmSoundUri?.let(Uri::parse) ?: Notifications.defaultAlarmUri()
        runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull()
    }

    SectionCard(stringResource(R.string.settings_alarm)) {
        Text(
            stringResource(R.string.settings_alarm_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Toggle(
            R.string.settings_alarm_notification,
            settings.alarmNotify
        ) { v -> vm.updateSettings { it.copy(alarmNotify = v) } }
        Toggle(
            R.string.settings_alarm_full_screen,
            settings.alarmFullScreen
        ) { v -> vm.updateSettings { it.copy(alarmFullScreen = v) } }
        Toggle(
            R.string.settings_alarm_vibrate,
            settings.alarmVibrate
        ) { v -> vm.updateSettings { it.copy(alarmVibrate = v) } }
        Toggle(R.string.settings_speak, settings.alarmSpeak) { v ->
            vm.updateSettings {
                it.copy(
                    alarmSpeak = v
                )
            }
        }
        Toggle(R.string.settings_alarm_quiz, settings.alarmQuiz) { v ->
            vm.updateSettings {
                it.copy(
                    alarmQuiz = v
                )
            }
        }
        if (settings.alarmQuiz) Text(
            stringResource(R.string.settings_alarm_quiz_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Toggle(
            R.string.settings_transfer_reminder,
            settings.transferReminder
        ) { v -> vm.updateSettings { it.copy(transferReminder = v) } }
        Text(
            stringResource(R.string.settings_transfer_reminder_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Toggle(
            R.string.settings_alarm_sound,
            settings.alarmSound
        ) { v -> vm.updateSettings { it.copy(alarmSound = v) } }
        if (settings.alarmSound) {
            Text(
                stringResource(
                    R.string.settings_alarm_current,
                    soundName ?: stringResource(R.string.settings_alarm_default)
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            ActionRow(
                { m ->
                    OutlinedButton(modifier = m, onClick = {
                        ringtonePicker.launch(
                            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_TYPE,
                                    RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE
                                )
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                .putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                                    Notifications.defaultAlarmUri()
                                )
                                .putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                    settings.alarmSoundUri?.let(Uri::parse)
                                ),
                        )
                    }) {
                        Text(
                            stringResource(R.string.settings_alarm_pick_ringtone),
                            textAlign = TextAlign.Center
                        )
                    }
                },
                { m ->
                    OutlinedButton(
                        modifier = m,
                        onClick = { musicPicker.launch(arrayOf("audio/*")) }) {
                        Text(
                            stringResource(R.string.settings_alarm_pick_music),
                            textAlign = TextAlign.Center
                        )
                    }
                },
            )
        }
        if (settings.alarmSound || settings.alarmSpeak) {
            Text(
                stringResource(
                    R.string.settings_alarm_volume,
                    persianDigits(settings.alarmVolume)
                )
            )
            Slider(
                value = settings.alarmVolume.toFloat(),
                onValueChange = { v -> vm.updateSettings { it.copy(alarmVolume = v.toInt()) } },
                valueRange = 10f..100f, steps = 8,
            )
        }
        Button(onClick = { alarm.preview(settings) }) { Text(stringResource(R.string.settings_alarm_test)) }
        OutlinedButton(onClick = {
            context.startActivity(
                Intent(context, AppTargets.alarm)
                    .putExtra(AlarmScreenArgs.TITLE, resources.getString(R.string.alarm_title, "—"))
                    .putExtra(AlarmScreenArgs.TEXT, resources.getString(R.string.alarm_text))
                    .putExtra(AlarmScreenArgs.QUIZ, settings.alarmQuiz)
                    .putExtra(AlarmScreenArgs.TEST, true)
                    .putExtra(AlarmScreenArgs.STATION, TEST_STATION_ID),
            )
        }) { Text(stringResource(R.string.settings_alarm_screen_test)) }
        OutlinedButton(onClick = {
            speaker.say(
                TEST_STATION_ID,
                Speaker.Phrase.DESTINATION,
                volumePercent = settings.alarmVolume
            )
        }) {
            Text(stringResource(R.string.settings_voice_test))
        }
    }
}

/** The station the alarm's tests show and say. */
private const val TEST_STATION_ID = 60

/** The station chime's sound: a ringtone or a music file; shown only while the chime is on. */
@Composable
internal fun StationSoundPicker(settings: AppSettings, vm: MainViewModel) {
    val context = LocalContext.current
    val ringtonePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
            val uri = result.data?.let {
                IntentCompat.getParcelableExtra(
                    it,
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    Uri::class.java
                )
            }
            vm.updateSettings { it.copy(arrivalSoundUri = uri?.toString()) }
        }
    val musicPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.updateSettings { it.copy(arrivalSoundUri = uri.toString()) }
        }
    val name = remember(settings.arrivalSoundUri) {
        val uri = settings.arrivalSoundUri?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(
            RingtoneManager.TYPE_NOTIFICATION
        )
        runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull()
    }
    Text(
        stringResource(
            R.string.settings_alarm_current,
            name ?: stringResource(R.string.settings_alarm_default)
        ),
        style = MaterialTheme.typography.bodySmall
    )
    ActionRow(
        { m ->
            OutlinedButton(modifier = m, onClick = {
                ringtonePicker.launch(
                    Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(
                            RingtoneManager.EXTRA_RINGTONE_TYPE,
                            RingtoneManager.TYPE_NOTIFICATION or RingtoneManager.TYPE_RINGTONE
                        )
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        .putExtra(
                            RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                            settings.arrivalSoundUri?.let(Uri::parse)
                        ),
                )
            }) {
                Text(
                    stringResource(R.string.settings_alarm_pick_ringtone),
                    textAlign = TextAlign.Center
                )
            }
        },
        { m ->
            OutlinedButton(modifier = m, onClick = { musicPicker.launch(arrayOf("audio/*")) }) {
                Text(
                    stringResource(R.string.settings_alarm_pick_music),
                    textAlign = TextAlign.Center
                )
            }
        },
    )
}
