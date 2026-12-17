package ir.metromax.data.journal

import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.util.UUID

/** Publish a closed file with an exclusive hard link in app-private storage. Never replace a recording. */
internal object RecordingWriter {
    fun name(device: String, stamp: String): String {
        val prefix = device.take(8).filter { it.isLetterOrDigit() || it == '-' }
        return "metromax-$prefix-$stamp-${UUID.randomUUID()}.json"
    }

    fun write(file: File, encode: (OutputStream) -> Unit) {
        val partial = File.createTempFile("recording-", ".part", file.parentFile)
        try {
            partial.outputStream().use { out ->
                val buffer = out.buffered()
                encode(buffer)
                buffer.flush()
                out.fd.sync()
            }
            Files.createLink(file.toPath(), partial.toPath())
        } finally {
            Files.deleteIfExists(partial.toPath())
        }
    }
}
