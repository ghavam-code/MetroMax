package ir.metromax.ui.survey

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkManager
import ir.metromax.R
import ir.metromax.data.journal.Recording
import ir.metromax.data.journal.RecordingFiles
import ir.metromax.online.OnlineResult
import ir.metromax.online.UploadRemover
import ir.metromax.online.UploadWorker
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.permissions.rememberResumeTick
import ir.metromax.ui.settings.shareExport
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The recordings kept on this phone as JSON: each one can be shared on purpose (a file to a PC, a message, a drive).
 * The file of a recording is written a moment AFTER it stops (by the upload work), so the list is read again when the
 * recording starts or stops, when that work changes state, and whenever the screen comes back.
 */
@Composable
internal fun RecordingsCard(recordingOn: Boolean) {
    val context = LocalContext.current
    var files by remember { mutableStateOf(emptyList<Recording>()) }
    var toDelete by remember { mutableStateOf<Recording?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val workStates by remember(context) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(UploadWorker.NOW_WORK_NAME)
            .map { infos -> infos.map { it.state } }
    }.collectAsStateWithLifecycle(emptyList())
    val resumed = rememberResumeTick()
    LaunchedEffect(recordingOn, workStates, resumed) { files = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { RecordingFiles(context).list() } }
    SectionCard(stringResource(R.string.recordings_title)) {
        if (failed) {
            Text(
                stringResource(R.string.recordings_delete_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (files.isEmpty()) {
            Text(
                stringResource(R.string.recordings_none),
                style = MaterialTheme.typography.bodySmall
            )
        }
        files.forEach { recording ->
            androidx.compose.runtime.key(recording.file.name) { SaveRecording(recording.file) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(recording.file.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(
                            R.string.recordings_line,
                            persianDigits((recording.file.length() / 1024).toString()),
                            formatTime(recording.file.lastModified()),
                            stringResource(if (recording.sent) R.string.recordings_sent else R.string.recordings_waiting),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedButton(onClick = { shareExport(context, recording.file) }) {
                    Text(stringResource(R.string.recordings_share))
                }
                TextButton(onClick = {
                    toDelete = recording
                }) { Text(stringResource(R.string.recordings_delete)) }
            }
        }
    }
    toDelete?.let { recording ->
        var email by remember(recording) { mutableStateOf("") }
        var password by remember(recording) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.recordings_delete_title)) },
            text = {
                androidx.compose.foundation.layout.Column {
                    Text(stringResource(R.string.recordings_delete_text, recording.file.name))
                    androidx.compose.material3.OutlinedTextField(
                        email, { email = it }, singleLine = true,
                        label = { Text(stringResource(R.string.online_admin_email)) })
                    androidx.compose.material3.OutlinedTextField(
                        password, { password = it }, singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        label = { Text(stringResource(R.string.online_admin_password)) })
                }
            },
            confirmButton = {
                TextButton(
                    enabled = recording.sent && !deleting && email.isNotBlank() && password.isNotBlank(),
                    onClick = {
                        // The online copy first: when that fails (no network) the file stays on the phone and the person is told.
                        scope.launch {
                            deleting = true
                            try {
                                val online =
                                    UploadRemover.remove(recording.file.name, email, password)
                                if (online is OnlineResult.Success) {
                                    files =
                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            RecordingFiles(context).run { delete(recording); list() }
                                        }
                                    failed = false
                                } else {
                                    failed = true
                                }
                            } finally {
                                deleting = false
                                password = ""
                                toDelete = null
                            }
                        }
                    }) { Text(stringResource(if (deleting) R.string.recordings_deleting else R.string.recordings_delete_confirm)) }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { toDelete = null }) {
                    Text(
                        stringResource(R.string.recordings_cancel)
                    )
                }
            },
        )
    }
}

/** Tehran time, Persian digits: when the recording was last written. */
private fun formatTime(millis: Long): String =
    persianDigits(SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("Asia/Tehran")
    }.format(Date(millis)))
