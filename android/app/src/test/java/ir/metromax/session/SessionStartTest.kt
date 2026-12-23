package ir.metromax.session

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SessionStartTest {
    @Test
    fun successfulMigrateThenLoadsTheExistingDeviceId() = runTest {
        val start = FakeStart()
        val id = start.load()
        assertEquals(STABLE_ID, id)
        assertTrue(start.migrated)
        assertEquals(1, start.deviceIdReads)
        assertFalse(start.mirrorLogged)
    }

    @Test
    fun mirrorFailureStillLoadsTheExistingDeviceId() = runTest {
        val start = FakeStart(mirrorFails = true)
        val id = start.load()
        assertEquals(STABLE_ID, id)
        assertTrue(start.migrated)
        assertEquals(1, start.deviceIdReads)
        assertTrue(start.mirrorLogged)
        assertFalse(start.inventedId)
    }

    @Test
    fun dataStoreFailureDoesNotLoadOrInventADeviceId() = runTest {
        val start = FakeStart(dataStoreFails = true)
        try {
            start.load()
            fail("DataStore failure must stay visible")
        } catch (e: IllegalStateException) {
            assertEquals("datastore", e.message)
        }
        assertFalse(start.migrated)
        assertEquals(0, start.deviceIdReads)
        assertFalse(start.inventedId)
        assertFalse(start.mirrorLogged)
    }

    @Test
    fun cancellationIsRethrownAndDoesNotLoadADeviceId() = runTest {
        val start = FakeStart(cancel = true)
        try {
            start.load()
            fail("Cancellation must be rethrown")
        } catch (e: CancellationException) {
            assertEquals("cancelled", e.message)
        }
        assertEquals(0, start.deviceIdReads)
        assertFalse(start.mirrorLogged)
    }

    @Test
    fun laterStartRewritesTheMirrorAndKeepsTheSameDeviceId() = runTest {
        val start = FakeStart(mirrorFails = true)
        assertEquals(STABLE_ID, start.load())
        start.mirrorFails = false
        start.deviceIdReads = 0
        start.mirrorLogged = false
        assertEquals(STABLE_ID, start.load())
        assertTrue(start.mirrorWritten)
        assertEquals(1, start.deviceIdReads)
        assertFalse(start.inventedId)
        assertFalse(start.mirrorLogged)
    }

    private class FakeStart(
        var mirrorFails: Boolean = false,
        private val dataStoreFails: Boolean = false,
        private val cancel: Boolean = false,
    ) {
        var migrated = false
        var deviceIdReads = 0
        var mirrorLogged = false
        var inventedId = false
        var mirrorWritten = false

        suspend fun load(): String = SessionStart.loadDeviceId(
            migrate = { migrate() },
            deviceId = { readDeviceId() },
            languageApplyFailure = { it is MirrorFail },
            onLanguageApplyFailure = { mirrorLogged = true },
        )

        private fun migrate() {
            if (cancel) throw CancellationException("cancelled")
            if (dataStoreFails) throw IllegalStateException("datastore")
            migrated = true
            if (mirrorFails) throw MirrorFail()
            mirrorWritten = true
        }

        private fun readDeviceId(): String {
            deviceIdReads++
            return STABLE_ID
        }
    }

    private class MirrorFail : Exception("locale mirror")

    private companion object {
        const val STABLE_ID = "stable-device-id"
    }
}
