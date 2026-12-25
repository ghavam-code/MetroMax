package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class NameDrawCacheTest {
    @Test
    fun sameRecordingReusesThePlacement() {
        val cache = NameDrawCache()
        val labels = Any()
        val key = NameDrawCache.Key(2f, Offset.Zero, Rect(0f, 0f, 100f, 100f), labels, emptySet(), emptyList(), true)
        var builds = 0
        val first = cache.namesFor(key) {
            builds++
            emptyList<CachedName>() to emptyList()
        }
        val second = cache.namesFor(key) {
            builds++
            emptyList<CachedName>() to emptyList()
        }
        assertEquals(1, builds)
        assertSame(first.first, second.first)
    }

    @Test
    fun aNewWindowBuildsAgain() {
        val cache = NameDrawCache()
        val labels = Any()
        val first = NameDrawCache.Key(2f, Offset.Zero, Rect(0f, 0f, 100f, 100f), labels, emptySet(), emptyList(), true)
        val next = first.copy(offset = Offset(12f, 0f))
        var builds = 0
        cache.namesFor(first) {
            builds++
            emptyList<CachedName>() to emptyList()
        }
        cache.namesFor(next) {
            builds++
            emptyList<CachedName>() to emptyList()
        }
        assertEquals(2, builds)
    }
}
