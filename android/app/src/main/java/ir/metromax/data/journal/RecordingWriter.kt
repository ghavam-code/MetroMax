package ir.metromax.data.journal

import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.util.UUID

/** Publish a closed file by renaming within the same directory in app-private storage. Never replace a recording. */
internal object RecordingWriter {
    /** The filename doubles as the queue key and must not identify a phone or a time. */
    fun name(): String = "metromax-${UUID.randomUUID()}.json"

    fun write(file: File, encode: (OutputStream) -> Unit) {
        val partial = File.createTempFile("recording-", ".part", file.parentFile)
        try {
            partial.outputStream().use { out ->
                val buffer = out.buffered()
                encode(buffer)
                buffer.flush()
                out.fd.sync()
            }
            // Android may deny hard links even within the application's own directory.
            synchronized(this) {
                Files.move(partial.toPath(), file.toPath())
            }
        } finally {
            Files.deleteIfExists(partial.toPath())
        }
    }
}
