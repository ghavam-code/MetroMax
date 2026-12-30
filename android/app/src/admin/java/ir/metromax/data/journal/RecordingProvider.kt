package ir.metromax.data.journal

import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File

/** Only explicit URI grants can read a recording. The receiver gets JSON through a pipe. */
class RecordingProvider : FileProvider() {
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode == "r")
        val app = checkNotNull(context)
        val file = File(RecordingFiles(app).dir, requireNotNull(uri.lastPathSegment))
        require(file.extension == "json" && file.canonicalFile.parentFile == RecordingFiles(app).dir.canonicalFile)
        require(uri == getUriForFile(app, "${app.packageName}.recordings", file))
        return openPipeHelper(uri, "application/json", null, file) { pipe, _, _, _, source ->
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe).use { RecordingVault.copy(requireNotNull(source), it) }
            } catch (error: Exception) {
                Log.w("RecordingProvider", "Share interrupted: ${error.javaClass.simpleName}")
            }
        }
    }
}
