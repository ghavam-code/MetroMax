package ir.metromax.data.reference

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineReceiptTest {
    @Test
    fun readerRollbackAndOnePartialAreRetained() {
        val versions = (1L..8L).toList()
        org.junit.Assert.assertEquals(setOf(2L, 4L, 5L, 8L), OfflineReceipt.retained(5, 4, 2, versions))
        org.junit.Assert.assertEquals(setOf(4L, 5L, 8L), OfflineReceipt.retained(5, 4, null, versions))
    }

    @Test
    fun streamedDigestIncludesTheLastPartialBlock() {
        val bytes = ByteArray(17001) { it.toByte() }
        org.junit.Assert.assertEquals(OfflineReceipt.sha256(bytes), OfflineReceipt.sha256(bytes.inputStream()))
    }

    private val hashes = mapOf(
        "guide/stories.json" to "a".repeat(64),
        "map/tehran.bin" to "b".repeat(64),
    )

    @Test
    fun sameVersionAndHashesMatch() {
        val text = OfflineReceipt.encode(9, hashes)
        assertTrue(OfflineReceipt.matches(text, 9, hashes))
    }

    @Test
    fun otherVersionOrChangedFileDoesNotMatch() {
        val text = OfflineReceipt.encode(9, hashes)
        assertFalse(OfflineReceipt.matches(text, 8, hashes))
        assertFalse(OfflineReceipt.matches(text, 9, hashes + ("map/tehran.bin" to "c".repeat(64))))
        assertFalse(OfflineReceipt.matches(text.dropLast(1) + "0", 9, hashes))
    }
}
