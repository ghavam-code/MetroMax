package ir.metromax.ui.survey

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Copy a completed private recording to a document chosen by the owner without storage permissions. */
@Composable
internal fun SaveRecording(file: File) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).use { output ->
                        ir.metromax.data.journal.RecordingVault.copy(file, output)
                    }
                }
                R.string.recordings_saved
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                R.string.recordings_save_error
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    TextButton(onClick = { destination.launch(file.name) }) {
        Text(stringResource(R.string.recordings_save))
    }
}
