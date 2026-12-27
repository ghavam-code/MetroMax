package ir.metromax.online

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.EOFException

class OfflineDeliveryTest {
    @Test fun assemblesOnlyExactChunks() = runBlocking {
        val content = ByteArray(1048581) { it.toByte() }
        val result = OfflineDelivery.assemble(content.size) { start ->
            content.copyOfRange(start, minOf(start + 1048576, content.size))
        }
        assertArrayEquals(content, result)
    }

    @Test fun rejectsShortLongOrOversizedInput() {
        for (size in listOf(0, 3, 5, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { OfflineDelivery.assemble(size) { ByteArray(4) } }
            }
        }
    }

    @Test fun lostConnectionNeverReturnsPartialPackage() {
        assertThrows(EOFException::class.java) {
            runBlocking {
                OfflineDelivery.assemble(1048577) {
                    if (it > 0) throw EOFException()
                    ByteArray(1048576)
                }
            }
        }
    }
}
