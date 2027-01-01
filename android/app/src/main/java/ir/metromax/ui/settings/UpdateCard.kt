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
import androidx.work.WorkInfo
import androidx.work.WorkManager
import ir.metromax.update.UpdateDownload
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
    var installAllowed by remember { mutableStateOf(context.packageManager.canRequestPackageInstalls()) }
    val manager = remember { WorkManager.getInstance(context.applicationContext) }
    var watching by remember(initial) { mutableStateOf(initial) }
    androidx.compose.runtime.LaunchedEffect(watching) {
        val info = watching ?: return@LaunchedEffect
        manager.getWorkInfosForUniqueWorkFlow(UpdateDownload.name(info)).collect { states ->
            val work = states.firstOrNull { !it.state.isFinished } ?: states.firstOrNull() ?: return@collect
            stage = when (work.state) {
                WorkInfo.State.SUCCEEDED -> {
                    val file = File(context.cacheDir, "updates/${info.sha256}.apk")
                    if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { file.isFile })
                        Stage.Ready(file, info) else Stage.Found(info)
                }
                WorkInfo.State.FAILED -> if (stage is Stage.Downloading) Stage.Message(R.string.update_bad_file) else Stage.Found(info)
                WorkInfo.State.CANCELLED -> Stage.Found(info)
                else -> {
                    progress = work.progress.getInt(UpdateDownload.PERCENT, 0) / 100f
                    Stage.Downloading(info)
                }
            }
        }
    }
    fun install(ready: Stage.Ready) {
        scope.launch {
            val granted = context.packageManager.canRequestPackageInstalls()
            val launched = updater.install(ready.file, ready.info)
            waiting = !granted && !launched
            if (granted && !launched) stage = Stage.Message(R.string.update_blocked)
        }
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        installAllowed = context.packageManager.canRequestPackageInstalls()
        val resumeInstall = waiting && installAllowed
        waiting = false
        if (resumeInstall) {
            (stage as? Stage.Ready)?.let(::install)
        }
        onPauseOrDispose { }
    }

    fun check() {
        watching = null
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
        watching = info
        UpdateDownload.start(manager, info)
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
                OutlinedButton(onClick = { manager.cancelUniqueWork(UpdateDownload.name(s.info)) }) {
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
                if (!installAllowed)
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
