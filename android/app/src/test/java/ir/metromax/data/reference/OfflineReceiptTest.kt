package ir.metromax.data.reference

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineReceiptTest {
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
