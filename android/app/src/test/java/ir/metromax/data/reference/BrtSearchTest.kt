package ir.metromax.data.reference

import ir.metromax.engine.ReplayTest
import ir.metromax.model.AppLanguage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Current BRT names stay searchable in Persian and English; retired ids do not return. */
class BrtSearchTest {
    private val network = ReplayTest().loadReferenceForTmp().network

    @Test
    fun persianAndEnglishQueriesFindTheCurrentPlatforms() {
        assertTrue(network.search("محلاتی").map { it.id }.containsAll(listOf(105427, 105429)))
        assertTrue(network.search("Mahallati", AppLanguage.ENGLISH).any { it.id == 105429 || it.id == 105427 })
        assertTrue(network.search("ائمه اطهار").map { it.id }.containsAll(listOf(105407, 105409)))
        assertTrue(network.search("قصر فیروزه").map { it.id }.containsAll(listOf(105415, 105417)))
        assertTrue(network.search("سی و دوم").map { it.id }.containsAll(listOf(103415, 103417)))
        assertTrue(network.search("پاسدارگمنام شرقی").any { it.id == 105422 })
        assertTrue(network.search("پاسدارگمنام غربی").any { it.id == 105426 })
        assertTrue(network.search("Pasdar", AppLanguage.ENGLISH).any { it.id == 105422 || it.id == 105426 })
        assertFalse(network.search("محلاتی").any { it.id == 5062 })
        val first = network.search("سی و دوم").first()
        assertTrue(first.id == 103415 || first.id == 103417)
    }
}
