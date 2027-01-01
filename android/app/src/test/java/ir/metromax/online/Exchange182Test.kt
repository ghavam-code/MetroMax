package ir.metromax.online

import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class Exchange182Test {
    private class Fake(base: String, private val status: Int) : HttpURLConnection(URL(base)) {
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
        override fun getResponseCode(): Int {
            if (status == -1) throw SocketTimeoutException()
            if (status == -2) throw java.net.UnknownHostException()
            if (status == -3) throw javax.net.ssl.SSLHandshakeException("fixture")
            return status
        }
        override fun getInputStream() = ByteArrayInputStream("true".toByteArray())
        override fun getErrorStream() = ByteArrayInputStream(ByteArray(0))
        override fun getHeaderField(name: String?) = null
    }

    @Test fun gateCanRetryButMutationsCannotReplayEvenAfterLostResponse() {
        val primary = "https://first.invalid"
        val secondary = "https://second.invalid"
        val read = setOf("recording_allowed", "verified_reference", "verified_offline_chunk")
        val write = setOf("submit_recording", "login_flow_v4", "chat_send", "submit_points", "login_change")
        for (rpc in read + write) for (status in listOf(200, 400, 401, 403, 404, 409, 422, 429, 502, 503, 504, -1, -2, -3)) {
            val picker = OnlineHostPicker(primary, secondary, nowMs = { 1L })
            val plan = picker.plan("POST", "rest/v1/rpc/$rpc") { true }
            val sent = mutableListOf<String>()
            val result = runCatching {
                OnlineDatabase.execute(plan, null, emptyMap(), false,
                    { Fake(it, if (it == primary) status else 200) }) { sent.add(it.url.toString()) }
            }
            val failed = status < 0 || status >= 500
            val replay = failed && rpc in read
            assertEquals(if (replay) listOf(primary, secondary) else listOf(primary), sent)
            if (status < 0 && !replay) assertTrue(result.exceptionOrNull() is java.io.IOException)
            else assertEquals(if (replay) 200 else status, result.getOrThrow().code)
            assertEquals(if (failed) secondary else primary, picker.hostsInOrder().first())
        }
    }
}
