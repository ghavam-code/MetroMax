package ir.metromax.ui.settings

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue



import ir.metromax.ui.components.permissions.rememberPermissionGate
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.model.City
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.permissions.PermissionsPanel
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits
import java.io.File
import androidx.core.content.ContextCompat

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onCityChanged: () -> Unit = {}) {
    val gate = rememberPermissionGate()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val trip by vm.trip.collectAsStateWithLifecycle()
    val tracking by vm.tracking.collectAsStateWithLifecycle()
    val deviceId by vm.deviceId.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PermissionsPanel(showAll = true)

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

        CityPicker(City.of(settings.city), rideOn = trip != null || tracking.trackingOn) { city -> vm.setCity(city); onCityChanged() }

        SectionCard(stringResource(R.string.settings_theme)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

@Composable
internal fun Toggle(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

internal fun Context.copy(text: String) {
    ContextCompat.getSystemService(this, ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("device id", text))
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
