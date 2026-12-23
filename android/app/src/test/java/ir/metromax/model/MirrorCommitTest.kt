package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MirrorCommitTest {
    @Test
    fun memoryNewAndDiskOldStillNeedsAWrite() {
        val prefs = FakeMirror(diskLanguage = "fa", diskConfirmed = true)
        prefs.failNextCommit = true
        assertFalse(prefs.persist("en", true))
        assertEquals("en", prefs.memoryLanguage)
        assertEquals("fa", prefs.diskLanguage)
        assertEquals(null, prefs.committedLanguage)
        assertTrue(
            MirrorCommit.needsWrite(
                "en", true,
                prefs.committedLanguage, prefs.committedConfirmed,
                prefs.memoryLanguage, prefs.memoryConfirmed,
            )
        )
    }

    @Test
    fun failedCommitDoesNotCountAsDurable() {
        val prefs = FakeMirror()
        prefs.failNextCommit = true
        assertFalse(prefs.persist("en", true))
        assertEquals(null, prefs.committedLanguage)
        assertEquals(null, prefs.committedConfirmed)
    }

    @Test
    fun repeatedCommitFailuresKeepPending() {
        val phone = FakeApply()
        phone.mirror.failCommits = 2
        phone.choose("en")
        assertTrue(phone.pending)
        phone.choose("en")
        assertTrue(phone.pending)
        phone.choose("en")
        assertFalse(phone.pending)
        assertEquals("en", phone.mirror.diskLanguage)
    }

    @Test
    fun retryInTheSameProcessRewritesAfterAFailedCommit() {
        val prefs = FakeMirror(diskLanguage = "fa", diskConfirmed = true)
        prefs.failNextCommit = true
        assertFalse(prefs.persist("en", true))
        assertTrue(prefs.persist("en", true))
        assertEquals("en", prefs.diskLanguage)
        assertEquals("en", prefs.memoryLanguage)
        assertEquals(2, prefs.commitCalls)
    }

    @Test
    fun processDeathReloadsTheDiskValue() {
        val prefs = FakeMirror(diskLanguage = "fa", diskConfirmed = true)
        prefs.failNextCommit = true
        prefs.persist("en", true)
        prefs.killProcess()
        assertEquals("fa", prefs.memoryLanguage)
        assertEquals("fa", prefs.diskLanguage)
        assertEquals(null, prefs.committedLanguage)
    }

    @Test
    fun nextStartWritesFromTheRealDiskValue() {
        val prefs = FakeMirror(diskLanguage = "fa", diskConfirmed = true)
        prefs.failNextCommit = true
        prefs.persist("en", true)
        prefs.killProcess()
        assertTrue(prefs.persist("en", true))
        assertEquals("en", prefs.diskLanguage)
        assertEquals("en", prefs.memoryLanguage)
    }

    @Test
    fun recoveryClearsPendingOnlyAfterADurableWrite() {
        val phone = FakeApply()
        phone.mirror.failNextCommit = true
        phone.choose("en")
        assertTrue(phone.pending)
        phone.choose("en")
        assertFalse(phone.pending)
        assertEquals("en", phone.mirror.diskLanguage)
    }

    @Test
    fun pendingStaysUntilTheDiskWriteSucceeds() {
        val phone = FakeApply()
        phone.mirror.failCommits = 1
        phone.choose("en")
        assertTrue(phone.pending)
        assertEquals("en", phone.stored)
        assertEquals("fa", phone.mirror.diskLanguage)
        assertEquals("en", phone.mirror.memoryLanguage)
    }

    @Test
    fun deviceIdStaysAvailableWhenTheMirrorWriteFails() {
        val phone = FakeApply()
        phone.mirror.failNextCommit = true
        phone.choose("en")
        assertEquals("stable-device-id", phone.deviceId)
    }

    @Test
    fun revertAfterFailure() {
        val p = FakeMirror()

        assertTrue(p.persist("fa", true))

        p.failNextCommit = true
        assertFalse(p.persist("en", true))

        assertTrue(p.persist("fa", true))

        assertEquals("fa", p.memoryLanguage)
        assertEquals("fa", p.diskLanguage)
        assertTrue(p.memoryConfirmed)
        assertTrue(p.diskConfirmed)
    }

    @Test
    fun reverseRevertAfterFailure() {
        val p = FakeMirror()
        assertTrue(p.persist("en", true))
        p.failNextCommit = true
        assertFalse(p.persist("fa", true))
        assertTrue(p.persist("en", true))
        assertEquals("en", p.memoryLanguage)
        assertEquals("en", p.diskLanguage)
    }

    @Test
    fun retrySameLanguageAfterPersianThenEnglishFailure() {
        val p = FakeMirror()
        assertTrue(p.persist("fa", true))
        p.failNextCommit = true
        assertFalse(p.persist("en", true))
        assertTrue(p.persist("en", true))
        assertEquals("en", p.memoryLanguage)
        assertEquals("en", p.diskLanguage)
    }

    @Test
    fun retrySameLanguageAfterEnglishThenPersianFailure() {
        val p = FakeMirror()
        assertTrue(p.persist("en", true))
        p.failNextCommit = true
        assertFalse(p.persist("fa", true))
        assertTrue(p.persist("fa", true))
        assertEquals("fa", p.memoryLanguage)
        assertEquals("fa", p.diskLanguage)
    }

    @Test
    fun revertAfterSeveralEnglishFailures() {
        val p = FakeMirror()
        assertTrue(p.persist("fa", true))
        p.failCommits = 2
        assertFalse(p.persist("en", true))
        assertFalse(p.persist("en", true))
        assertEquals("en", p.memoryLanguage)
        assertEquals("fa", p.diskLanguage)
        assertTrue(p.persist("fa", true))
        assertEquals("fa", p.memoryLanguage)
        assertEquals("fa", p.diskLanguage)
    }

    @Test
    fun revertAfterSeveralPersianFailures() {
        val p = FakeMirror()
        assertTrue(p.persist("en", true))
        p.failCommits = 2
        assertFalse(p.persist("fa", true))
        assertFalse(p.persist("fa", true))
        assertEquals("fa", p.memoryLanguage)
        assertEquals("en", p.diskLanguage)
        assertTrue(p.persist("en", true))
        assertEquals("en", p.memoryLanguage)
        assertEquals("en", p.diskLanguage)
    }

    @Test
    fun failedConfirmedChangeStillRewrites() {
        val p = FakeMirror()
        assertTrue(p.persist("fa", true))
        p.failNextCommit = true
        assertFalse(p.persist("fa", false))
        assertEquals(false, p.memoryConfirmed)
        assertEquals(true, p.diskConfirmed)
        assertTrue(p.persist("fa", true))
        assertEquals("fa", p.memoryLanguage)
        assertTrue(p.memoryConfirmed)
        assertTrue(p.diskConfirmed)
    }

    @Test
    fun processDeathAfterFailureThenRevertUsesDisk() {
        val p = FakeMirror()
        assertTrue(p.persist("fa", true))
        p.failNextCommit = true
        assertFalse(p.persist("en", true))
        p.killProcess()
        assertEquals("fa", p.memoryLanguage)
        assertEquals("fa", p.diskLanguage)
        assertTrue(p.persist("fa", true))
        assertEquals("fa", p.diskLanguage)
    }

    @Test
    fun completeReselectDoesNotWriteTheMirrorAgain() {
        val prefs = FakeMirror()
        assertTrue(prefs.persist("en", true))
        val calls = prefs.commitCalls
        assertTrue(prefs.persist("en", true))
        assertEquals(calls, prefs.commitCalls)
    }

    @Test
    fun revertKeepsDataStoreMirrorCurrentAndPendingAligned() {
        val phone = FakeApply()
        phone.choose("fa")
        assertFalse(phone.pending)
        phone.mirror.failNextCommit = true
        phone.choose("en")
        assertTrue(phone.pending)
        assertEquals("en", phone.stored)
        assertEquals("en", phone.mirror.memoryLanguage)
        assertEquals("fa", phone.mirror.diskLanguage)
        assertEquals("fa", phone.current)
        phone.choose("fa")
        assertFalse(phone.pending)
        assertEquals("fa", phone.stored)
        assertEquals("fa", phone.mirror.memoryLanguage)
        assertEquals("fa", phone.mirror.diskLanguage)
        assertEquals("fa", phone.current)
        assertEquals("fa", phone.notificationLanguage)
    }

    @Test
    fun memoryMatchWithoutASuccessfulCommitStillNeedsAWrite() {
        assertTrue(
            MirrorCommit.needsWrite(
                "en", true,
                committedLanguage = null, committedConfirmed = null,
                memoryLanguage = "en", memoryConfirmed = true,
            )
        )
        assertFalse(
            MirrorCommit.needsWrite(
                "en", true,
                committedLanguage = "en", committedConfirmed = true,
                memoryLanguage = "en", memoryConfirmed = true,
            )
        )
        assertTrue(
            MirrorCommit.needsWrite(
                "fa", true,
                committedLanguage = "fa", committedConfirmed = true,
                memoryLanguage = "en", memoryConfirmed = true,
            )
        )
    }

    /** Memory and disk stay separate, as SharedPreferencesImpl does after a failed commit. */
    private class FakeMirror(
        diskLanguage: String = "fa",
        diskConfirmed: Boolean = true,
    ) {
        var memoryLanguage = diskLanguage
        var memoryConfirmed = diskConfirmed
        var diskLanguage = diskLanguage
        var diskConfirmed = diskConfirmed
        var committedLanguage: String? = null
        var committedConfirmed: Boolean? = null
        var failNextCommit = false
        var failCommits = 0
        var commitCalls = 0

        fun persist(language: String, confirmed: Boolean): Boolean {
            if (MirrorCommit.needsWrite(
                    language,
                    confirmed,
                    committedLanguage,
                    committedConfirmed,
                    memoryLanguage,
                    memoryConfirmed,
                )
            ) {
                commitCalls++
                memoryLanguage = language
                memoryConfirmed = confirmed
                val fail = failNextCommit || failCommits > 0
                if (failNextCommit) failNextCommit = false
                if (failCommits > 0) failCommits--
                if (fail) {
                    committedLanguage = null
                    committedConfirmed = null
                    return false
                }
                diskLanguage = memoryLanguage
                diskConfirmed = memoryConfirmed
                committedLanguage = language
                committedConfirmed = confirmed
            }
            return true
        }

        fun killProcess() {
            memoryLanguage = diskLanguage
            memoryConfirmed = diskConfirmed
            committedLanguage = null
            committedConfirmed = null
        }
    }

    private class FakeApply {
        val mirror = FakeMirror()
        var stored = "fa"
        var pending = false
        var current = "fa"
        val deviceId = "stable-device-id"
        val notificationLanguage: String get() = mirror.memoryLanguage

        fun choose(language: String) {
            stored = language
            pending = true
            if (!mirror.persist(language, true)) return
            current = language
            pending = false
        }
    }
}
