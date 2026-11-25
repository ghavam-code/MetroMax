package ir.metromax.online

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Retains the HTTP status without retaining the oversized response or confusing it with a network failure. */
class ResponseTooLargeException(val code: Int) : IOException("HTTP response exceeds size limit")

/** Reads at most the byte limit plus one probe byte; the caller owns closing the stream and connection. */
fun readBoundedResponseBody(input: InputStream, limitBytes: Int, code: Int): String {
    require(limitBytes >= 0) { "Invalid response limit" }
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    val output = ByteArrayOutputStream(minOf(limitBytes, buffer.size))
    while (true) {
        val remaining = limitBytes - output.size()
        val length = if (remaining >= buffer.size) buffer.size else remaining + 1
        val count = input.read(buffer, 0, length)
        if (count < 0) return output.toString(Charsets.UTF_8.name())
        if (count > remaining) throw ResponseTooLargeException(code)
        output.write(buffer, 0, count)
    }
}
