package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocaleSyncTest {
    @Test
    fun unconfirmedStartDoesNotAdoptOrWrite() {
        val result = LocaleSync.onStart(
            LocaleSync.Input(confirmed = false, stored = AppLanguage.PERSIAN, systemOverride = AppLanguage.ENGLISH)
        )
        assertFalse(result.adoptOverride)
        assertFalse(result.writeSystemLocales)
        assertEquals(AppLanguage.PERSIAN, result.language)
    }

    @Test
    fun androidSettingsChangeIsAdoptedBeforeAnyWrite() {
        val result = LocaleSync.onStart(
            LocaleSync.Input(confirmed = true, stored = AppLanguage.PERSIAN, systemOverride = AppLanguage.ENGLISH)
        )
        assertTrue(result.adoptOverride)
        assertFalse(result.writeSystemLocales)
        assertEquals(AppLanguage.ENGLISH, result.language)
    }

    @Test
    fun clearedOverrideKeepsTheInAppLanguage() {
        val result = LocaleSync.onStart(
            LocaleSync.Input(confirmed = true, stored = AppLanguage.ENGLISH, systemOverride = null)
        )
        assertFalse(result.adoptOverride)
        assertFalse(result.writeSystemLocales)
        assertEquals(AppLanguage.ENGLISH, result.language)
    }

    @Test
    fun inAppChoiceWritesTheSystemList() {
        val result = LocaleSync.afterInAppChoice(AppLanguage.ENGLISH)
        assertTrue(result.writeSystemLocales)
        assertEquals(AppLanguage.ENGLISH, result.language)
    }
}
