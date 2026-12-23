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
        assertTrue(MirrorCommit.needsWrite("en", true, prefs.committedLanguage, prefs.committedConfirmed))
    }

    @Test
    fun failedCommitDoesNotCountAsDurable() {
        val prefs = FakeMirror()
        prefs.failNextCommit = true
        assertFalse(prefs.persist("en", true))
        assertEquals(null, prefs.committedLanguage)
    }

    @Test
    fun repeatedCommitFailuresKeepPending() {
        val phone = FakeApply()
        phone.mirror.failCommits = 2
        phone.chooseEnglish()
        assertTrue(phone.pending)
        phone.chooseEnglish()
        assertTrue(phone.pending)
        phone.chooseEnglish()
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
    }

    @Test
    fun recoveryClearsPendingOnlyAfterADurableWrite() {
        val phone = FakeApply()
        phone.mirror.failNextCommit = true
        phone.chooseEnglish()
        assertTrue(phone.pending)
        phone.chooseEnglish()
        assertFalse(phone.pending)
        assertEquals("en", phone.mirror.diskLanguage)
    }

    @Test
    fun pendingStaysUntilTheDiskWriteSucceeds() {
        val phone = FakeApply()
        phone.mirror.failCommits = 1
        phone.chooseEnglish()
        assertTrue(phone.pending)
        assertEquals("en", phone.stored)
        assertEquals("fa", phone.mirror.diskLanguage)
    }

    @Test
    fun deviceIdStaysAvailableWhenTheMirrorWriteFails() {
        val phone = FakeApply()
        phone.mirror.failNextCommit = true
        phone.chooseEnglish()
        assertEquals("stable-device-id", phone.deviceId)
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
    fun memoryMatchWithoutASuccessfulCommitStillNeedsAWrite() {
        assertTrue(MirrorCommit.needsWrite("en", true, committedLanguage = null, committedConfirmed = null))
        assertFalse(MirrorCommit.needsWrite("en", true, committedLanguage = "en", committedConfirmed = true))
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
            if (MirrorCommit.needsWrite(language, confirmed, committedLanguage, committedConfirmed)) {
                commitCalls++
                memoryLanguage = language
                memoryConfirmed = confirmed
                val fail = failNextCommit || failCommits > 0
                if (failNextCommit) failNextCommit = false
                if (failCommits > 0) failCommits--
                if (fail) return false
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
        val deviceId = "stable-device-id"

        fun chooseEnglish() {
            stored = "en"
            pending = true
            if (!mirror.persist("en", true)) return
            pending = false
        }
    }
}
