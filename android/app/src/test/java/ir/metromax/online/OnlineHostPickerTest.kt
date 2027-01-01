package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineHostPickerTest {
    @Test fun failedUploadOverridesHealthyHeadWithoutReplayingWrite() {
        var clock = 0L
        val picker = OnlineHostPicker("https://a", "https://b", nowMs = { clock })
        val rpc = "rest/v1/rpc/submit_recording"
        val upload = picker.plan("POST", rpc) { true }
        assertEquals("https://a", upload.hosts.single())
        upload.result(upload.hosts.single(), false)
        clock = 299999
        assertEquals("https://b", picker.plan("POST", rpc) { error("early") }.hosts.single())
        clock++
        assertEquals("https://a", picker.plan("POST", rpc) { true }.hosts.single())
    }

    @Test fun lateResponsesCannotChangeTheNewLease() {
        var clock = 0L
        val picker = OnlineHostPicker("https://a", "https://b", nowMs = { clock })
        val old = picker.plan("GET", "data") { true }
        clock = 300000
        val current = picker.plan("GET", "data") { false }
        old.result("https://a", true)
        old.result("https://b", false)
        assertEquals("https://b", picker.plan("POST", "write") { error("unexpected probe") }.hosts.single())
        current.result("https://a", true)
        assertEquals("https://a", picker.hostsInOrder().first())
    }

    @Test fun failureRejectsLateSuccessButAllowsTheSameReadsFallback() {
        val picker = OnlineHostPicker("https://a", "https://b")
        val first = picker.plan("GET", "data") { true }
        val slow = picker.plan("POST", "write") { true }
        first.result("https://a", false)
        slow.result("https://a", true)
        first.result("https://b", true)
        assertEquals("https://b", picker.plan("POST", "write") { error("duplicate probe") }.hosts.single())
    }

    @Test fun headRestrictionsDoNotCountAsGatewayFailures() {
        for (code in listOf(200, 204, 401, 403, 405)) assertTrue(OnlineHostPicker.probeReachable(code))
        for (code in listOf(0, 302, 502, 503, 504)) assertFalse(OnlineHostPicker.probeReachable(code))
    }

    @Test
    fun onlyExactReferencePostsCanRetryOnTheOtherHost() {
        val picker = OnlineHostPicker("https://gateway", "https://direct")
        val hosts = listOf("https://gateway", "https://direct")
        for (rpc in listOf("verified_reference", "verified_offline_chunk")) {
            val path = "rest/v1/rpc/$rpc"
            assertEquals(hosts, picker.hostsFor("POST", path))
            assertEquals(hosts.take(1), picker.hostsFor("POST", "${path}_other"))
            assertEquals(hosts.take(1), picker.hostsFor("DELETE", path))
        }
        for (rpc in listOf("submit_recording", "app_register", "login_password", "login_flow_v4")) {
            assertEquals(hosts.take(1), picker.hostsFor("POST", "rest/v1/rpc/$rpc"))
        }
        picker.remember(hosts.last())
        assertEquals(hosts.reversed(), picker.hostsFor("POST", "rest/v1/rpc/verified_offline_chunk"))
    }

    @Test
    fun failedGatewayRoutesAllWritesOnceAndExpiresEvenDuringTraffic() {
        var clock = 0L
        val picker = OnlineHostPicker("https://gateway", "https://direct", nowMs = { clock })
        picker.prepare { false }
        for (rpc in listOf("submit_recording", "login_flow_v4", "submit_points", "chat_send")) {
            assertEquals(listOf("https://direct"), picker.hostsFor("POST", "rest/v1/rpc/$rpc"))
        }
        assertEquals(2, picker.hostsFor("POST", "rest/v1/rpc/recording_allowed").size)
        clock = 299999
        picker.remember("https://direct")
        picker.prepare { error("early probe") }
        clock++
        picker.prepare { true }
        assertEquals(listOf("https://gateway"), picker.hostsFor("POST"))
        picker.forget("https://gateway")
        picker.prepare { false }
        assertEquals(listOf("https://direct"), picker.hostsFor("POST"))
    }

    @Test
    fun simultaneousRequestsShareOneProbe() {
        val count = java.util.concurrent.atomic.AtomicInteger()
        val picker = OnlineHostPicker("https://gateway", "https://direct")
        List(12) { kotlin.concurrent.thread { picker.prepare { count.incrementAndGet(); true } } }
            .forEach { it.join() }
        assertEquals(1, count.get())
    }

    @Test
    fun onlyReadsMayReplayAcrossHosts() {
        val picker = OnlineHostPicker("https://first", "https://second")
        for (method in listOf("GET", "HEAD")) assertEquals(2, picker.hostsFor(method).size)
        for (method in listOf("POST", "PUT", "DELETE", "PATCH")) {
            assertEquals(listOf("https://first"), picker.hostsFor(method))
        }
        picker.remember("https://second")
        assertEquals(listOf("https://second"), picker.hostsFor("POST"))
    }

    @Test
    fun primaryComesBeforeSecondary() {
        val picker = OnlineHostPicker(
            "https://online.metromaxiran.ir/",
            "https://dhdfumrmiymbyfdnlois.supabase.co",
        )
        assertEquals(
            listOf(
                "https://online.metromaxiran.ir",
                "https://dhdfumrmiymbyfdnlois.supabase.co",
            ),
            picker.hostsInOrder(),
        )
    }

    @Test
    fun stickyWinnerIsTriedFirstUntilItExpires() {
        var now = 1_000L
        val picker = OnlineHostPicker(
            "https://online.metromaxiran.ir",
            "https://dhdfumrmiymbyfdnlois.supabase.co",
            nowMs = { now },
            stickyMs = 1_000,
        )
        picker.remember("https://dhdfumrmiymbyfdnlois.supabase.co/")
        assertEquals(
            "https://dhdfumrmiymbyfdnlois.supabase.co",
            picker.hostsInOrder().first(),
        )
        now = 2_500L
        assertEquals(
            "https://online.metromaxiran.ir",
            picker.hostsInOrder().first(),
        )
    }

    @Test
    fun forgetDropsStickyHost() {
        val picker = OnlineHostPicker(
            "https://online.metromaxiran.ir",
            "https://example.supabase.co",
        )
        picker.remember("https://example.supabase.co")
        picker.forget("https://example.supabase.co")
        assertEquals("https://online.metromaxiran.ir", picker.hostsInOrder().first())
    }

    @Test
    fun blankOrHttpBasesAreIgnored() {
        val picker = OnlineHostPicker("http://insecure.example", "")
        assertTrue(picker.hostsInOrder().isEmpty())
    }

    @Test
    fun onlyGatewayAndMissingCodesFailover() {
        assertTrue(OnlineHostPicker.shouldFailover(0))
        assertTrue(OnlineHostPicker.shouldFailover(502))
        assertTrue(OnlineHostPicker.shouldFailover(504))
        assertFalse(OnlineHostPicker.shouldFailover(200))
        assertFalse(OnlineHostPicker.shouldFailover(401))
        assertFalse(OnlineHostPicker.shouldFailover(404))
    }
}
