package ir.metromax.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlRailTest {
    @Test
    fun ltrRailSitsOnTheLeftAndRtlRailOnTheRight() {
        val ltr = controlRailBounds(400f, 800f, 48f, 160f, 10f, rtl = false)
        val rtl = controlRailBounds(400f, 800f, 48f, 160f, 10f, rtl = true)
        assertEquals(10f, ltr.left, 0f)
        assertEquals(400f - 10f, rtl.right, 0f)
        assertEquals(800f - 10f, ltr.bottom, 0f)
        assertEquals(ltr.bottom, rtl.bottom, 0f)
        assertTrue(rtl.left > ltr.right)
    }
}
