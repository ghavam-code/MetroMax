package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/** Verifies byte limits independently of HTTP, including short reads and the single overflow probe. */
class BoundedResponseBodyTest {
    @Test
    fun acceptsEmptyAndExactlyAtLimitBodies() {
        assertEquals("", readBoundedResponseBody(ByteArrayInputStream(byteArrayOf()), 0, 200))
        assertEquals(
            "abcd",
            readBoundedResponseBody(ByteArrayInputStream("abcd".toByteArray()), 4, 200)
        )
    }

    @Test
    fun decodesUtf8AfterShortReadsWithoutCountingCharactersAsBytes() {
        val text = "مترو"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val input = object : ByteArrayInputStream(bytes) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                super.read(buffer, offset, minOf(length, 1))
        }
        assertEquals(text, readBoundedResponseBody(input, bytes.size, 200))
        assertThrows(ResponseTooLargeException::class.java) {
            readBoundedResponseBody(ByteArrayInputStream(bytes), text.length, 200)
        }
    }

    @Test
    fun stopsAtOneByteBeyondLimitAndRetainsHttpStatus() {
        val input = ByteArrayInputStream(ByteArray(100))
        val failure = assertThrows(ResponseTooLargeException::class.java) {
            readBoundedResponseBody(
                input,
                4,
                206
            )
        }
        assertEquals(206, failure.code)
        assertEquals(95, input.available())
        assertThrows(ResponseTooLargeException::class.java) {
            readBoundedResponseBody(
                ByteArrayInputStream(byteArrayOf(1)),
                0,
                500
            )
        }
    }

    @Test
    fun enforcesFourMegabyteBoundaryAcrossMultipleBuffers() {
        val limit = 4 * 1024 * 1024
        assertEquals(
            limit,
            readBoundedResponseBody(
                ByteArrayInputStream(ByteArray(limit) { 'a'.code.toByte() }),
                limit,
                200
            ).length
        )
        val input = ByteArrayInputStream(ByteArray(limit + 100))
        assertThrows(ResponseTooLargeException::class.java) {
            readBoundedResponseBody(
                input,
                limit,
                200
            )
        }
        assertEquals(99, input.available())
    }

    @Test
    fun preservesNetworkFailuresAndRejectsInvalidLimits() {
        val input = object : InputStream() {
            override fun read(): Int = throw IOException("Connection closed")
        }
        assertThrows(IOException::class.java) { readBoundedResponseBody(input, 4, 200) }
        assertThrows(IllegalArgumentException::class.java) {
            readBoundedResponseBody(
                ByteArrayInputStream(byteArrayOf()),
                -1,
                200
            )
        }
    }
}
