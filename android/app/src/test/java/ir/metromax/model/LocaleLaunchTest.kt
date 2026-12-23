package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocaleLaunchTest {
    @Test
    fun unconfirmedWrapStaysPersianEvenIfSystemOverrideExists() {
        assertEquals(
            AppLanguage.PERSIAN,
            LocaleLaunch.wrapLanguage(false, AppLanguage.ENGLISH, AppLanguage.ENGLISH),
        )
    }

    @Test
    fun confirmedWrapPrefersSystemOverrideOverTheMirror() {
        assertEquals(
            AppLanguage.ENGLISH,
            LocaleLaunch.wrapLanguage(true, AppLanguage.PERSIAN, AppLanguage.ENGLISH),
        )
        assertEquals(
            AppLanguage.PERSIAN,
            LocaleLaunch.wrapLanguage(true, AppLanguage.ENGLISH, AppLanguage.PERSIAN),
        )
    }

    @Test
    fun emptyOverrideKeepsTheMirror() {
        assertEquals(
            AppLanguage.ENGLISH,
            LocaleLaunch.wrapLanguage(true, AppLanguage.ENGLISH, null),
        )
        assertEquals(
            AppLanguage.PERSIAN,
            LocaleLaunch.wrapLanguage(true, AppLanguage.PERSIAN, null),
        )
    }

    @Test
    fun staleMirrorIsRewritten() {
        assertTrue(
            LocaleLaunch.mirrorNeedsWrite(
                AppLanguage.ENGLISH, true, AppLanguage.PERSIAN, true,
            )
        )
        assertFalse(
            LocaleLaunch.mirrorNeedsWrite(
                AppLanguage.ENGLISH, true, AppLanguage.ENGLISH, true,
            )
        )
    }
}
