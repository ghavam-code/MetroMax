package ir.metromax.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageApplyTest {
    @Test
    fun completeApplyNeedsDataStoreMirrorAndSystemLocales() {
        assertTrue(LanguageApply.complete(ready()))
        assertFalse(LanguageApply.complete(ready().copy(mirrorMatches = false)))
        assertFalse(LanguageApply.complete(ready().copy(systemOverride = AppLanguage.PERSIAN)))
        assertFalse(LanguageApply.complete(ready().copy(pending = true)))
        assertFalse(LanguageApply.complete(ready().copy(systemReadFailed = true)))
    }

    @Test
    fun emptySystemListKeepsTheInAppLanguage() {
        assertTrue(LanguageApply.complete(ready().copy(systemOverride = null)))
    }

    @Test
    fun olderAndroidDoesNotWaitForLocaleManager() {
        assertTrue(
            LanguageApply.complete(
                ready().copy(checksSystemLocales = false, systemOverride = AppLanguage.PERSIAN),
            )
        )
    }

    @Test
    fun successfulReselectIsSkipped() {
        assertTrue(LanguageApply.skipRedundantChoice(AppLanguage.ENGLISH, firstRun = false, ready()))
        assertFalse(LanguageApply.skipRedundantChoice(AppLanguage.PERSIAN, firstRun = false, ready()))
        assertFalse(LanguageApply.skipRedundantChoice(AppLanguage.ENGLISH, firstRun = true, ready()))
    }

    @Test
    fun unfinishedMirrorOrLocaleManagerIsNotSkipped() {
        val staleMirror = ready().copy(mirrorMatches = false, pending = true)
        val staleSystem = ready().copy(systemOverride = AppLanguage.PERSIAN, pending = true)
        assertFalse(LanguageApply.skipRedundantChoice(AppLanguage.ENGLISH, firstRun = false, staleMirror))
        assertFalse(LanguageApply.skipRedundantChoice(AppLanguage.ENGLISH, firstRun = false, staleSystem))
        assertFalse(LanguageApply.complete(staleMirror))
        assertFalse(LanguageApply.complete(staleSystem))
    }

    @Test
    fun pendingApplyIsNotAnAndroidSettingsChange() {
        assertFalse(
            LanguageApply.adoptSystemOverride(
                pending = true,
                stored = AppLanguage.ENGLISH,
                systemOverride = AppLanguage.PERSIAN,
            )
        )
        assertTrue(
            LanguageApply.adoptSystemOverride(
                pending = false,
                stored = AppLanguage.ENGLISH,
                systemOverride = AppLanguage.PERSIAN,
            )
        )
    }

    @Test
    fun firstRunStaysUntilThePendingApplyFinishes() {
        assertTrue(LanguageApply.showFirstRunPage(confirmed = false, pending = false, introDone = false))
        assertTrue(LanguageApply.showFirstRunPage(confirmed = true, pending = true, introDone = false))
        assertFalse(LanguageApply.showFirstRunPage(confirmed = true, pending = false, introDone = false))
        assertFalse(LanguageApply.showFirstRunPage(confirmed = true, pending = true, introDone = true))
    }

    @Test
    fun retryFinishesAStaleMirrorWithoutASecondDataStoreLanguage() {
        val phone = FakePhone(mirrorFailsOnce = true)
        try {
            phone.choose(AppLanguage.ENGLISH)
        } catch (e: IllegalStateException) {
            assertTrue(e.message == "mirror")
        }
        assertTrue(phone.pending)
        assertTrue(phone.stored == AppLanguage.ENGLISH)
        assertTrue(phone.mirror == AppLanguage.PERSIAN)
        phone.choose(AppLanguage.ENGLISH)
        assertFalse(phone.pending)
        assertTrue(phone.mirror == AppLanguage.ENGLISH)
        assertTrue(phone.system == AppLanguage.ENGLISH)
        assertTrue(phone.dataStoreWrites == 1)
    }

    @Test
    fun retryFinishesAFailedLocaleManagerApply() {
        val phone = FakePhone(localeFailsOnce = true)
        try {
            phone.choose(AppLanguage.ENGLISH)
        } catch (e: IllegalStateException) {
            assertTrue(e.message == "locale")
        }
        assertTrue(phone.pending)
        assertTrue(phone.mirror == AppLanguage.ENGLISH)
        assertTrue(phone.system == AppLanguage.PERSIAN)
        phone.choose(AppLanguage.ENGLISH)
        assertFalse(phone.pending)
        assertTrue(phone.system == AppLanguage.ENGLISH)
        assertTrue(phone.dataStoreWrites == 1)
    }

    @Test
    fun successfulReselectDoesNotWriteOrRecreate() {
        val phone = FakePhone()
        phone.choose(AppLanguage.ENGLISH)
        val writes = phone.dataStoreWrites
        val recreates = phone.recreates
        phone.choose(AppLanguage.ENGLISH)
        assertTrue(phone.dataStoreWrites == writes)
        assertTrue(phone.recreates == recreates)
        assertFalse(phone.pending)
    }

    @Test
    fun nextStartFinishesAPendingApplyInsteadOfAdoptingTheOldSystemLanguage() {
        val phone = FakePhone(localeFailsOnce = true)
        try {
            phone.choose(AppLanguage.ENGLISH)
        } catch (e: IllegalStateException) {
            assertTrue(e.message == "locale")
        }
        phone.restart()
        assertFalse(phone.pending)
        assertTrue(phone.stored == AppLanguage.ENGLISH)
        assertTrue(phone.system == AppLanguage.ENGLISH)
    }

    private fun ready() = LanguageApply.State(
        stored = AppLanguage.ENGLISH,
        confirmed = true,
        mirrorMatches = true,
        systemOverride = AppLanguage.ENGLISH,
        checksSystemLocales = true,
        pending = false,
    )

    /** In-memory phone: DataStore, mirror and LocaleManager can fail independently. */
    private class FakePhone(
        private var mirrorFailsOnce: Boolean = false,
        private var localeFailsOnce: Boolean = false,
    ) {
        var stored = AppLanguage.PERSIAN
        var confirmed = true
        var mirror = AppLanguage.PERSIAN
        var system = AppLanguage.PERSIAN
        var pending = false
        var dataStoreWrites = 0
        var recreates = 0

        fun choose(language: AppLanguage) {
            val state = snapshot()
            if (LanguageApply.skipRedundantChoice(language, firstRun = false, state)) return
            if (!(confirmed && stored == language)) {
                stored = language
                confirmed = true
                pending = true
                dataStoreWrites++
            } else if (!pending) {
                pending = true
            }
            if (mirrorFailsOnce) {
                mirrorFailsOnce = false
                error("mirror")
            }
            mirror = language
            if (localeFailsOnce) {
                localeFailsOnce = false
                error("locale")
            }
            system = language
            pending = false
            recreates++
        }

        fun restart() {
            if (!pending || !confirmed) return
            choose(stored)
        }

        private fun snapshot() = LanguageApply.State(
            stored = stored,
            confirmed = confirmed,
            mirrorMatches = mirror == stored && confirmed,
            systemOverride = system,
            checksSystemLocales = true,
            pending = pending,
        )
    }
}
