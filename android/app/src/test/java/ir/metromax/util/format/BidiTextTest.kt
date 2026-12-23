package ir.metromax.util.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BidiTextTest {
    @Test
    fun persian_names_are_isolated_and_english_names_are_not() {
        assertFalse(hasRtl("Meydan-e Azadi"))
        assertTrue(hasRtl("پایانه آزادی"))
        assertEquals("Meydan-e Azadi", bidiIsolate("Meydan-e Azadi"))
        assertEquals("\u2068پایانه آزادی\u2069", bidiIsolate("پایانه آزادی"))
    }

    @Test
    fun isolated_walk_keeps_the_english_metres_outside_the_persian_name() {
        val line = "Walk from \"Meydan-e Azadi\" to \"${bidiIsolate("پایانه آزادی")}\" • 424 m (about 6 min)"
        assertTrue(line.contains("\u2068پایانه آزادی\u2069"))
        assertTrue(line.endsWith("424 m (about 6 min)"))
        assertFalse(line.contains("پایانه آزادی • 424"))
    }
}
