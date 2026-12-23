package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageRetryTest {
    @Test
    fun retryUsesTheFailedRequestWhenDataStoreNeverWrote() {
        val session = FakeSession()
        session.choose(AppLanguage.ENGLISH, dataStoreFails = true)
        assertEquals(AppLanguage.PERSIAN, session.stored)
        assertTrue(session.error)
        assertEquals(AppLanguage.ENGLISH, session.retryTarget())
        session.retry()
        assertEquals(AppLanguage.ENGLISH, session.stored)
        assertFalse(session.error)
        assertNull(session.failed)
    }

    @Test
    fun retryAfterDataStoreWriteStillUsesEnglish() {
        val session = FakeSession()
        session.choose(AppLanguage.ENGLISH, mirrorFails = true)
        assertEquals(AppLanguage.ENGLISH, session.stored)
        session.retry()
        assertEquals(AppLanguage.ENGLISH, session.mirror)
        assertFalse(session.pending)
    }

    @Test
    fun retryAfterMirrorFailureCompletesTheMirror() {
        val session = FakeSession()
        session.choose(AppLanguage.ENGLISH, mirrorFails = true)
        assertEquals(AppLanguage.PERSIAN, session.mirror)
        session.retry()
        assertEquals(AppLanguage.ENGLISH, session.mirror)
    }

    @Test
    fun retryAfterLocaleManagerFailureCompletesTheSystemList() {
        val session = FakeSession()
        session.choose(AppLanguage.ENGLISH, localeFails = true)
        assertEquals(AppLanguage.PERSIAN, session.system)
        session.retry()
        assertEquals(AppLanguage.ENGLISH, session.system)
        assertFalse(session.error)
    }

    @Test
    fun choosingAnotherLanguageReplacesTheFailedTarget() {
        val session = FakeSession()
        session.choose(AppLanguage.ENGLISH, dataStoreFails = true)
        session.choose(AppLanguage.PERSIAN)
        assertEquals(AppLanguage.PERSIAN, session.stored)
        assertNull(session.failed)
    }

    @Test
    fun successClearsTheErrorAndTheFailedTarget() {
        val session = FakeSession()
        session.choose(AppLanguage.ENGLISH, dataStoreFails = true)
        session.retry()
        assertFalse(session.error)
        assertNull(session.failed)
    }

    @Test
    fun rotationKeepsTheFailedTarget() {
        val session = FakeSession()
        session.choose(AppLanguage.ENGLISH, dataStoreFails = true)
        val rotated = session.copyForRotation()
        assertEquals(AppLanguage.ENGLISH, rotated.retryTarget())
        assertTrue(rotated.error)
    }

    @Test
    fun concurrentChoiceIsIgnoredWhileSaving() {
        val session = FakeSession()
        session.saving = true
        session.choose(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.PERSIAN, session.stored)
        assertEquals(0, session.writes)
    }

    @Test
    fun completeReselectDoesNotWriteOrRecreate() {
        val session = FakeSession()
        session.choose(AppLanguage.ENGLISH)
        val writes = session.writes
        val recreates = session.recreates
        session.choose(AppLanguage.ENGLISH)
        assertEquals(writes, session.writes)
        assertEquals(recreates, session.recreates)
    }

    @Test
    fun firstRunRetryUsesTheFailedRequest() {
        assertEquals(
            AppLanguage.ENGLISH,
            LanguageRetry.target(AppLanguage.ENGLISH, AppLanguage.PERSIAN),
        )
        assertEquals(
            AppLanguage.PERSIAN,
            LanguageRetry.target(null, AppLanguage.PERSIAN),
        )
    }

    @Test
    fun firstRunEnglishFailureRetriesEnglish() {
        val page = FakeFirstRun()
        page.select(AppLanguage.ENGLISH)
        page.confirm(fails = true)
        page.retry()
        assertEquals(AppLanguage.ENGLISH, page.applied)
        assertEquals(AppLanguage.ENGLISH, page.lastConfirm)
    }

    @Test
    fun firstRunPersianFailureRetriesPersian() {
        val page = FakeFirstRun()
        page.select(AppLanguage.PERSIAN)
        page.confirm(fails = true)
        page.retry()
        assertEquals(AppLanguage.PERSIAN, page.applied)
    }

    @Test
    fun firstRunEnglishFailureThenPersianAppliesPersian() {
        val page = FakeFirstRun()
        page.select(AppLanguage.ENGLISH)
        page.confirm(fails = true)
        page.select(AppLanguage.PERSIAN)
        page.retry()
        assertEquals(AppLanguage.PERSIAN, page.lastConfirm)
        page.confirm()
        assertEquals(AppLanguage.PERSIAN, page.applied)
    }

    @Test
    fun firstRunPersianFailureThenEnglishAppliesEnglish() {
        val page = FakeFirstRun()
        page.select(AppLanguage.PERSIAN)
        page.confirm(fails = true)
        page.select(AppLanguage.ENGLISH)
        page.confirm()
        assertEquals(AppLanguage.ENGLISH, page.applied)
    }

    @Test
    fun firstRunSeveralSelectionChangesKeepTheLastVisibleChoice() {
        val page = FakeFirstRun()
        page.select(AppLanguage.ENGLISH)
        page.confirm(fails = true)
        page.select(AppLanguage.PERSIAN)
        page.select(AppLanguage.ENGLISH)
        page.select(AppLanguage.PERSIAN)
        page.retry()
        assertEquals(AppLanguage.PERSIAN, page.lastConfirm)
        assertEquals(page.displayed, page.lastConfirm)
    }

    @Test
    fun firstRunRotationAfterErrorKeepsTheFailedVisibleChoice() {
        val page = FakeFirstRun()
        page.select(AppLanguage.ENGLISH)
        page.confirm(fails = true)
        val rotated = page.copyForRotation()
        assertTrue(rotated.error)
        assertEquals(AppLanguage.ENGLISH, rotated.displayed)
        rotated.retry()
        assertEquals(AppLanguage.ENGLISH, rotated.lastConfirm)
        assertFalse(rotated.error)
    }

    @Test
    fun firstRunRotationAfterSelectionChangeKeepsTheNewChoice() {
        val page = FakeFirstRun()
        page.select(AppLanguage.ENGLISH)
        page.confirm(fails = true)
        page.select(AppLanguage.PERSIAN)
        val rotated = page.copyForRotation()
        rotated.confirm()
        assertEquals(AppLanguage.PERSIAN, rotated.applied)
        assertFalse(rotated.error)
    }

    @Test
    fun firstRunSuccessClearsTheError() {
        val page = FakeFirstRun()
        page.select(AppLanguage.ENGLISH)
        page.confirm(fails = true)
        page.retry()
        assertFalse(page.error)
        assertEquals(AppLanguage.ENGLISH, page.applied)
    }

    @Test
    fun firstRunConcurrentConfirmIsIgnoredWhileSaving() {
        val page = FakeFirstRun()
        page.saving = true
        page.select(AppLanguage.ENGLISH)
        page.confirm()
        assertEquals(null, page.applied)
        assertEquals(0, page.writes)
    }

    @Test
    fun firstRunCompleteReselectDoesNotWriteOrRecreate() {
        val page = FakeFirstRun()
        page.select(AppLanguage.ENGLISH)
        page.confirm()
        val writes = page.writes
        val recreates = page.recreates
        page.confirm()
        assertEquals(writes, page.writes)
        assertEquals(recreates, page.recreates)
    }

    private class FakeSession {
        var stored = AppLanguage.PERSIAN
        var mirror = AppLanguage.PERSIAN
        var system = AppLanguage.PERSIAN
        var pending = false
        var error = false
        var failed: AppLanguage? = null
        var saving = false
        var writes = 0
        var recreates = 0

        fun retryTarget() = LanguageRetry.target(failed, stored)

        fun retry() = choose(retryTarget())

        fun copyForRotation() = FakeSession().also {
            it.stored = stored
            it.mirror = mirror
            it.system = system
            it.pending = pending
            it.error = error
            it.failed = failed
        }

        fun choose(
            language: AppLanguage,
            dataStoreFails: Boolean = false,
            mirrorFails: Boolean = false,
            localeFails: Boolean = false,
        ) {
            if (saving) return
            saving = true
            failed = language
            error = false
            try {
                if (stored == language && mirror == language && system == language && !pending) {
                    failed = null
                    return
                }
                if (dataStoreFails) error("datastore")
                if (stored != language) {
                    stored = language
                    writes++
                }
                pending = true
                if (mirrorFails) error("mirror")
                mirror = language
                if (localeFails) error("locale")
                system = language
                pending = false
                recreates++
                failed = null
            } catch (e: IllegalStateException) {
                error = true
            } finally {
                saving = false
            }
        }
    }

    /** First-run page: continue and retry both apply the visible chip. */
    private class FakeFirstRun {
        var displayed = AppLanguage.PERSIAN
        var applied: AppLanguage? = null
        var lastConfirm: AppLanguage? = null
        var error = false
        var saving = false
        var writes = 0
        var recreates = 0

        fun select(language: AppLanguage) {
            if (saving) return
            if (displayed != language) {
                displayed = language
                error = false
            }
        }

        fun retry() = confirm()

        fun confirm(fails: Boolean = false) {
            if (saving) return
            lastConfirm = displayed
            if (applied == displayed && !error) return
            saving = true
            try {
                if (fails) error("save")
                applied = displayed
                writes++
                recreates++
                error = false
            } catch (e: IllegalStateException) {
                error = true
            } finally {
                saving = false
            }
        }

        fun copyForRotation() = FakeFirstRun().also {
            it.displayed = displayed
            it.applied = applied
            it.lastConfirm = lastConfirm
            it.error = error
            it.writes = writes
            it.recreates = recreates
        }
    }
}
