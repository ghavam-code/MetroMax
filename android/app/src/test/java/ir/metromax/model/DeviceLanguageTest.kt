package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** First-run preselection must follow the phone's system tag, not a later app override. */
class DeviceLanguageTest {
    @Test
    fun englishPhoneSelectsEnglish() {
        assertEquals(AppLanguage.ENGLISH, DeviceLanguage.preselect("en-US"))
        assertEquals(AppLanguage.ENGLISH, DeviceLanguage.preselect("en-GB"))
    }

    @Test
    fun persianPhoneSelectsPersian() {
        assertEquals(AppLanguage.PERSIAN, DeviceLanguage.preselect("fa-IR"))
        assertEquals(AppLanguage.PERSIAN, DeviceLanguage.preselect("fa"))
    }

    @Test
    fun otherOrMissingPhoneLanguageSelectsPersian() {
        assertEquals(AppLanguage.PERSIAN, DeviceLanguage.preselect("ar"))
        assertEquals(AppLanguage.PERSIAN, DeviceLanguage.preselect("de-DE"))
        assertEquals(AppLanguage.PERSIAN, DeviceLanguage.preselect(null))
        assertEquals(AppLanguage.PERSIAN, DeviceLanguage.preselect(""))
    }
}
