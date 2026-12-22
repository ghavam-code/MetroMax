package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguageTest {
    @Test
    fun unknownTagFallsBackToPersian() {
        assertEquals(AppLanguage.PERSIAN, AppLanguage.of(null))
        assertEquals(AppLanguage.PERSIAN, AppLanguage.of(""))
        assertEquals(AppLanguage.PERSIAN, AppLanguage.of("de"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.of("EN"))
        assertEquals(AppLanguage.PERSIAN, AppLanguage.of("fa"))
    }

    @Test
    fun preselectUsesEnglishOnlyWhenThePhoneIsEnglish() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.preselect("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.preselect("en-US"))
        assertEquals(AppLanguage.PERSIAN, AppLanguage.preselect("fa"))
        assertEquals(AppLanguage.PERSIAN, AppLanguage.preselect("ar"))
        assertEquals(AppLanguage.PERSIAN, AppLanguage.preselect(null))
    }

    @Test
    fun onlyPersianIsRtl() {
        assertTrue(AppLanguage.PERSIAN.rtl)
        assertFalse(AppLanguage.ENGLISH.rtl)
    }
}
