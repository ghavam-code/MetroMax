package ir.metromax.ui.settings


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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.LocalActivity
import ir.metromax.ui.MainActivity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.model.AppLanguage
import ir.metromax.model.City
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.permissions.PermissionsPanel
import ir.metromax.ui.components.permissions.rememberPermissionGate
import ir.metromax.util.format.persianDigits
import java.io.File

@Composable
fun SettingsScreen(vm: MainViewModel, onCityChanged: () -> Unit = {}) {
    val gate = rememberPermissionGate()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val languageSaving by vm.languageSaving.collectAsStateWithLifecycle()
    val languageError by vm.languageError.collectAsStateWithLifecycle()
    val languageTarget by vm.languageTarget.collectAsStateWithLifecycle()
    val trip by vm.trip.collectAsStateWithLifecycle()
    val tracking by vm.tracking.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PermissionsPanel(showAll = true)

        SectionCard(stringResource(R.string.settings_group_stations)) {
            Text(
                stringResource(R.string.settings_group_stations_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Toggle(
                R.string.settings_heads_up,
                settings.arrivalHeadsUp
            ) { v -> vm.updateSettings { it.copy(arrivalHeadsUp = v) } }
            Toggle(
                R.string.settings_vibrate,
                settings.arrivalVibrate
            ) { v -> vm.updateSettings { it.copy(arrivalVibrate = v) } }
            Toggle(
                R.string.settings_sound,
                settings.arrivalSound
            ) { v -> vm.updateSettings { it.copy(arrivalSound = v) } }
            if (settings.arrivalSound) StationSoundPicker(settings, vm)
            if (settings.arrivalSound || settings.arrivalSpeak) {
                Text(
                    stringResource(
                        R.string.settings_station_volume,
                        persianDigits(settings.arrivalVolume)
                    )
                )
                Slider(
                    value = settings.arrivalVolume.toFloat(),
                    onValueChange = { v -> vm.updateSettings { it.copy(arrivalVolume = v.toInt()) } },
                    valueRange = 10f..100f, steps = 8,
                )
            }
            Toggle(
                R.string.settings_speak,
                settings.arrivalSpeak
            ) { v -> vm.updateSettings { it.copy(arrivalSpeak = v) } }
        }

        AlarmSettings(settings, vm)
        WatchSettings()

        DeviceLockCard(settings.deviceLock) { on -> vm.updateSettings { it.copy(deviceLock = on) } }

        CityPicker(
            City.of(settings.city),
            rideOn = trip != null || tracking.trackingOn
        ) { city -> vm.setCity(city); onCityChanged() }

        LanguagePicker(
            AppLanguage.of(settings.language),
            saving = languageSaving,
            error = languageError,
            applyComplete = vm.languageFullyApplied(settings, AppLanguage.of(settings.language)),
            retryLanguage = languageTarget,
        ) { language ->
            vm.setLanguage(language) { recreate ->
                if (recreate) (activity as? MainActivity)?.recreateForLanguage()
                    ?: activity?.recreate()
            }
        }

        ir.metromax.monitoring.Monitor.Preferences()
        VersionCard(vm.appVersion)
    }
}

@Composable
internal fun Toggle(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

internal fun Context.copy(text: String) {
    ContextCompat.getSystemService(this, ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText("device id", text))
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
