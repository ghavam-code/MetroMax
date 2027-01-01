package ir.metromax.update

import org.junit.Assert.*
import org.junit.Test

class UpdatePolicyTest {
    private val info = UpdateInfo(999, "1.1.999", "https://metromaxiran.ir/download/MetroMax-1.1.999-aaaaaaaaaaaaaaaa.apk",
        "a".repeat(64), size = 123, packageName = "ir.metromax")

    @Test fun clockBoundaries() {
        val start = 10_000_000L
        assertTrue(UpdatePolicy.due(0, 0, start))
        assertFalse(UpdatePolicy.due(start, start, start + 7199999))
        assertTrue(UpdatePolicy.due(start, start, start + 7200000))
        assertTrue(UpdatePolicy.due(start, start, start + 21600000))
        assertTrue(UpdatePolicy.due(start, start, start - 500))
        assertFalse(UpdatePolicy.due(0, start, start + 1000))
    }

    @Test fun onlyExactVersionedOfficialUrl() {
        assertTrue(UpdatePolicy.newer(info))
        for (bad in listOf(info.url.replace("https:", "http:"), info.url + "?token", info.url.replace(".ir/", ".ir.invalid/"),
                info.url.replace("999","998"))) assertFalse(info.copy(url = bad).official())
        assertFalse(info.copy(packageName = "ir.metromax.admin").official())
        assertFalse(info.copy(size = 0).official())
        assertFalse(info.copy(size = Long.MAX_VALUE).official())
        assertFalse(info.copy(sha256 = "b".repeat(64)).official())
        assertFalse(UpdatePolicy.newer(info.copy(versionCode = ir.metromax.BuildConfig.VERSION_CODE)))
        assertFalse(UpdatePolicy.newer(info.copy(versionCode = 1)))
        assertNull(UpdateInfo.parse("invalid"))
    }
}
