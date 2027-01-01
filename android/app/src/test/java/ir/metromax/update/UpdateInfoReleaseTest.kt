package ir.metromax.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateInfoReleaseTest {
    @Test
    fun usable_over_requires_https_and_newer_code() {
        val info = UpdateInfo(200, "1.1.200", "https://example.com/a.apk", "a".repeat(64))
        assertTrue(info.usableOver(199))
        assertFalse(info.usableOver(200))
        assertFalse(info.usableOver(201))
        assertFalse(info.copy(sha256 = "z".repeat(64)).usableOver(199))
        assertFalse(UpdateInfo(200, "1.1.200", "http://insecure/a.apk", "a".repeat(64)).usableOver(1))
    }
}
