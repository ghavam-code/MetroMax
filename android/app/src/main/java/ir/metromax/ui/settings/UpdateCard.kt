package ir.metromax.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.update.AppUpdater
import ir.metromax.update.UpdateCheck
import ir.metromax.update.UpdateInfo
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.launch
import java.io.File

private sealed interface Stage {
    data object Idle : Stage
    data object Checking : Stage
    data class Found(val info: UpdateInfo) : Stage
    data class Downloading(val info: UpdateInfo) : Stage
    data class Ready(val file: File, val info: UpdateInfo) : Stage
    data class Message(val text: Int) : Stage
}

/**
 * "Look for a new version", then download and install it, without leaving the app. Shown in the
 * settings (about card) and on the screen of an expired version. [textColor]: for the dark board.
 */
@Composable
fun UpdateCard(modifier: Modifier = Modifier, textColor: Color = Color.Unspecified, initial: UpdateInfo? = null) {
    if (ir.metromax.BuildConfig.ADMIN_EDITION) {
        Text(stringResource(R.string.settings_admin_update_pc), modifier = modifier, color = textColor)
        return
    }
    val context = LocalContext.current
    if (!ir.metromax.update.UpdatePolicy.enabled) { ir.metromax.ui.OfficialSite(); return }
    val updater = remember { AppUpdater(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf<Stage>(initial?.let { Stage.Found(it) } ?: Stage.Idle) }
    var progress by remember { mutableFloatStateOf(0f) }

    var waiting by remember { mutableStateOf(false) }
    var downloadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun install(ready: Stage.Ready) {
        scope.launch {
            val granted = context.packageManager.canRequestPackageInstalls()
            val launched = updater.install(ready.file, ready.info)
            waiting = !granted && !launched
            if (granted && !launched) stage = Stage.Message(R.string.update_blocked)
        }
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        if (waiting && context.packageManager.canRequestPackageInstalls()) {
            waiting = false
            (stage as? Stage.Ready)?.let(::install)
        }
        onPauseOrDispose { }
    }

    fun check() {
        stage = Stage.Checking
        scope.launch {
            stage = when (val r = updater.check()) {
                UpdateCheck.NotConfigured -> Stage.Message(R.string.update_not_configured)
                UpdateCheck.UpToDate -> Stage.Message(R.string.update_none)
                UpdateCheck.Failed -> Stage.Message(R.string.update_failed)
                is UpdateCheck.Available -> Stage.Found(r.info)
            }
        }
    }

    fun download(info: UpdateInfo) {
        progress = 0f
        stage = Stage.Downloading(info)
        downloadJob = scope.launch {
            val file = updater.download(info) { progress = it }
            stage = if (file != null) Stage.Ready(file, info) else Stage.Message(R.string.update_bad_file)
        }
    }

    Column(modifier.fillMaxWidth()) {
        ir.metromax.ui.OfficialSite()
        when (val s = stage) {
            Stage.Idle -> OutlinedButton(
                onClick = ::check,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.update_check)) }

            Stage.Checking -> Text(stringResource(R.string.update_checking), color = textColor)
            is Stage.Found -> {
                Text(
                    stringResource(R.string.update_found, persianDigits(s.info.versionName)),
                    color = textColor,
                    style = MaterialTheme.typography.titleSmall
                )
                if (s.info.notes.isNotBlank()) Text(
                    s.info.notes,
                    color = textColor,
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = { download(s.info) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) { Text(stringResource(R.string.update_download)) }
            }

            is Stage.Downloading -> {
                Text(
                    stringResource(
                        R.string.update_downloading,
                        persianDigits((progress * 100).toInt())
                    ), color = textColor
                )
                OutlinedButton(onClick = { downloadJob?.cancel(); stage = Stage.Found(s.info) }) {
                    Text(stringResource(android.R.string.cancel))
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                )
            }

            is Stage.Ready -> {
                Text(stringResource(R.string.update_ready), color = textColor)
                if (!context.packageManager.canRequestPackageInstalls())
                    Text(stringResource(R.string.update_permission_hint), color = textColor)
                Button(
                    onClick = { install(s) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) { Text(stringResource(R.string.update_install)) }
            }

            is Stage.Message -> {
                Text(
                    stringResource(s.text),
                    color = textColor,
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = ::check,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) { Text(stringResource(R.string.update_check)) }
            }
        }
    }
}
