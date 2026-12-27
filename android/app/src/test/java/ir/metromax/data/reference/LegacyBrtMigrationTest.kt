package ir.metromax.data.reference

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LegacyBrtMigrationTest {
    private val shipped = File(
        System.getProperty("metromax.repo") ?: "../..",
        "android/app/src/main/assets/database/brt_legacy_ids.csv",
    )

    @After
    fun restore() {
        LegacyBrtIds.install(shipped.readText())
    }

    @Test
    fun uniqueLogicalIdsMigrateAndAmbiguousIdsStay() {
        LegacyBrtIds.install(
            """
            old_id,old_name,new_id,status,candidates
            5062,شهید محلاتی,105427,logical,105427
            5099,دو ایستگاه,,ambiguous,101|102
            142,بسیج,,unmatched,
            """.trimIndent()
        )
        assertEquals(105427, LegacyBrtIds.mapped(5062))
        assertNull(LegacyBrtIds.mapped(5099))
        assertNull(LegacyBrtIds.mapped(142))
        assertEquals(listOf(105427, 142, 5099), LegacyBrtIds.migrate(listOf(5062, 142, 5099)))
        assertEquals(listOf(105427, 142), LegacyBrtIds.migrate(listOf(5062, 105427, 142)))
        assertTrue(LegacyBrtIds.installed())
        LegacyBrtIds.install("")
        assertFalse(LegacyBrtIds.installed())
        assertEquals(listOf(5062), LegacyBrtIds.migrate(listOf(5062)))
    }

    @Test
    fun shippedTableKeepsUnknownIdsAndDoesNotInventAPlatform() {
        LegacyBrtIds.install("\uFEFF" + shipped.readText().removePrefix("\uFEFF"))
        assertEquals(105427, LegacyBrtIds.mapped(5062))
        assertEquals(105427, LegacyBrtIds.currentId(5062))
        assertNull(LegacyBrtIds.mapped(142))
        assertEquals(142, LegacyBrtIds.currentId(142))
    }

    @Test
    fun fixtureStoreRewritesUniquePinsAndKeepsTheRest() {
        LegacyBrtIds.install(shipped.readText())
        val store = File.createTempFile("legacy-pins", ".txt")
        try {
            store.writeText("5062,142,5001")
            val first = LegacyBrtIds.migrate(store.readText().split(',').map { it.toInt() })
            store.writeText(first.joinToString(","))
            val second = LegacyBrtIds.migrate(store.readText().split(',').map { it.toInt() })
            assertEquals(listOf(105427, 142, 5001), first)
            assertNull(LegacyBrtIds.mapped(5001))
            assertEquals(first, second)
        } finally {
            store.delete()
        }
    }
}
