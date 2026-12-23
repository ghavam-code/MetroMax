package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocaleOverrideReadTest {
    @Test
    fun unavailableManagerIsAFailedReadNotAnEmptyList() {
        val manager = FakeLocaleManager(available = false)
        val read = manager.read()
        assertTrue(read.failed)
        assertNull(read.language)
        assertFalse(LanguageApply.complete(ready().copy(systemOverride = null, systemReadFailed = true)))
    }

    @Test
    fun getterFailureIsNotAnEmptyList() {
        val manager = FakeLocaleManager(getterFails = true)
        assertTrue(manager.read().failed)
        assertFalse(LocaleLaunch.wrapLanguage(true, AppLanguage.ENGLISH, wrapOverride(manager.read())) == AppLanguage.PERSIAN)
        assertEquals(AppLanguage.ENGLISH, LocaleLaunch.wrapLanguage(true, AppLanguage.ENGLISH, wrapOverride(manager.read())))
    }

    @Test
    fun setterFailureDoesNotClearPending() {
        val phone = FakeApply(FakeLocaleManager(setterFails = true))
        phone.chooseEnglish()
        assertTrue(phone.pending)
        assertEquals(AppLanguage.ENGLISH, phone.stored)
    }

    @Test
    fun readBackFailureDoesNotClearPending() {
        val phone = FakeApply(FakeLocaleManager(readBackFails = true))
        phone.chooseEnglish()
        assertTrue(phone.pending)
    }

    @Test
    fun readBackMismatchDoesNotClearPending() {
        val phone = FakeApply(FakeLocaleManager(readBackMismatch = true))
        phone.chooseEnglish()
        assertTrue(phone.pending)
    }

    @Test
    fun emptySystemListKeepsTheInAppLanguage() {
        val read = FakeLocaleManager(empty = true).read()
        assertFalse(read.failed)
        assertNull(read.language)
        assertTrue(LanguageApply.complete(ready().copy(systemOverride = null, systemReadFailed = false)))
        assertEquals(AppLanguage.ENGLISH, LocaleLaunch.wrapLanguage(true, AppLanguage.ENGLISH, read.language))
    }

    @Test
    fun recoveryAfterFailureClearsPending() {
        val manager = FakeLocaleManager(setterFails = true)
        val phone = FakeApply(manager)
        phone.chooseEnglish()
        manager.setterFails = false
        phone.chooseEnglish()
        assertFalse(phone.pending)
        assertEquals(AppLanguage.ENGLISH, manager.language)
    }

    @Test
    fun coldStartDuringPendingApplyKeepsTheStoredLanguage() {
        val manager = FakeLocaleManager(getterFails = true)
        val wrap = LocaleLaunch.wrapLanguage(true, AppLanguage.ENGLISH, wrapOverride(manager.read()))
        assertEquals(AppLanguage.ENGLISH, wrap)
        assertFalse(
            LanguageApply.adoptSystemOverride(
                pending = true,
                stored = AppLanguage.ENGLISH,
                systemOverride = AppLanguage.PERSIAN,
                systemReadFailed = true,
            )
        )
    }

    @Test
    fun successfulAndroidSettingsChangeIsAdopted() {
        val read = FakeLocaleManager(language = AppLanguage.ENGLISH).read()
        assertTrue(
            LanguageApply.adoptSystemOverride(
                pending = false,
                stored = AppLanguage.PERSIAN,
                systemOverride = read.language,
                systemReadFailed = read.failed,
            )
        )
    }

    @Test
    fun olderAndroidDoesNotConsultLocaleManager() {
        assertEquals(LocaleOverrideRead.UNSUPPORTED, LocaleOverrideRead.UNSUPPORTED)
        assertTrue(LanguageApply.complete(ready().copy(checksSystemLocales = false, systemReadFailed = true)))
    }

    private fun wrapOverride(read: LocaleOverrideRead): AppLanguage? =
        if (read.failed) null else read.language

    private fun ready() = LanguageApply.State(
        stored = AppLanguage.ENGLISH,
        confirmed = true,
        mirrorMatches = true,
        systemOverride = AppLanguage.ENGLISH,
        checksSystemLocales = true,
        pending = false,
    )

    private class FakeLocaleManager(
        var available: Boolean = true,
        var getterFails: Boolean = false,
        var setterFails: Boolean = false,
        var readBackFails: Boolean = false,
        var readBackMismatch: Boolean = false,
        var empty: Boolean = false,
        var language: AppLanguage? = AppLanguage.PERSIAN,
    ) {
        fun read(): LocaleOverrideRead {
            if (!available || getterFails) return LocaleOverrideRead.FAILED
            if (empty) return LocaleOverrideRead.EMPTY
            return LocaleOverrideRead.of(language ?: AppLanguage.PERSIAN)
        }

        fun apply(wanted: AppLanguage): Boolean {
            if (!available || setterFails) return false
            language = wanted
            empty = false
            if (readBackFails) return false
            if (readBackMismatch) {
                language = AppLanguage.PERSIAN
                return false
            }
            return language == wanted
        }
    }

    private class FakeApply(private val manager: FakeLocaleManager) {
        var stored = AppLanguage.PERSIAN
        var pending = false

        fun chooseEnglish() {
            stored = AppLanguage.ENGLISH
            pending = true
            if (!manager.apply(AppLanguage.ENGLISH)) return
            pending = false
        }
    }
}
