package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageMigrationTest {
    @Test
    fun freshInstallStaysUnconfirmed() {
        val result = LanguageMigration.decide(fresh())
        assertFalse(result.confirmed)
        assertTrue(result.markDone)
        assertEquals(AppLanguage.PERSIAN, result.language)
    }

    @Test
    fun previousInstallWithoutLanguageKeysGetsPersian() {
        val result = LanguageMigration.decide(fresh().copy(introDone = true))
        assertTrue(result.confirmed)
        assertEquals(AppLanguage.PERSIAN, result.language)
        assertTrue(result.markDone)
    }

    @Test
    fun missingConfirmedIsNotTheSameAsFalse() {
        val missing = LanguageMigration.decide(fresh().copy(hasCity = true, languageConfirmed = null))
        val explicit = LanguageMigration.decide(fresh().copy(hasCity = true, languageConfirmed = false))
        assertTrue(missing.confirmed)
        assertFalse(explicit.confirmed)
    }

    @Test
    fun alreadyConfirmedKeepsStoredLanguage() {
        val result = LanguageMigration.decide(
            fresh().copy(languageConfirmed = true, languageTag = "en", introDone = true)
        )
        assertTrue(result.confirmed)
        assertEquals(AppLanguage.ENGLISH, result.language)
    }

    @Test
    fun laterSettingsWritesDoNotPromoteAFreshInstall() {
        val first = LanguageMigration.decide(fresh())
        assertFalse(first.confirmed)
        val later = LanguageMigration.decide(
            fresh().copy(migrationDone = true, introDone = true, hasCity = true, hasTheme = true)
        )
        assertFalse(later.confirmed)
        assertFalse(later.markDone)
    }

    @Test
    fun themeOrDeviceLockAlsoCountAsAPreviousInstall() {
        assertTrue(LanguageMigration.decide(fresh().copy(hasTheme = true)).confirmed)
        assertTrue(LanguageMigration.decide(fresh().copy(hasDeviceLock = true)).confirmed)
    }

    private fun fresh() = LanguageMigration.Input(
        migrationDone = false,
        languageConfirmed = null,
        languageTag = null,
        introDone = false,
        hasCity = false,
        hasTheme = false,
        hasDeviceLock = false,
    )
}
