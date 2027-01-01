package ir.metromax.online

import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.data.journal.RecordingVault
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.*

/** Only a temporary encrypted recording and a loopback-only certificate enter this fixture. */
class Upload182Test {
    @Test fun streamAndLoseReply() {
        val args = InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue(args.getString("fixture") == "Metro182QA")
        val certificate = Base64.decode(args.getString("ca"), Base64.DEFAULT)
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            setCertificateEntry("local", CertificateFactory.getInstance("X.509")
                .generateCertificate(certificate.inputStream()))
        }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
        val ssl = SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "sample-${java.util.UUID.randomUUID()}.json")
        try {
            RecordingVault.write(file) { it.write("""{"synthetic":1}""".toByteArray()) }
            val picker = OnlineHostPicker("https://127.0.0.1:8412/a", "https://127.0.0.1:8412/b")
            fun exchange(case: String): OnlineDatabase.HttpResult {
                val plan = picker.plan("POST", "rest/v1/rpc/submit_recording") { true }
                assertEquals(1, plan.hosts.size)
                return OnlineDatabase.execute(plan, null, emptyMap(), false, { base ->
                    (URL("$base/$case").openConnection() as HttpsURLConnection).apply {
                        sslSocketFactory = ssl.socketFactory
                        instanceFollowRedirects = false
                        requestMethod = "POST"
                        readTimeout = 10000
                        connectTimeout = 10000
                    }
                }) { connection ->
                    if (case == "before") throw IOException("offline fixture")
                    connection.doOutput = true
                    connection.setChunkedStreamingMode(1024)
                    connection.outputStream.use { RecordingVault.copy(file, it) }
                }
            }
            for (status in listOf(502, 503, 504, 429)) {
                val result = exchange(status.toString())
                assertEquals(status, result.code)
                if (status == 429) assertEquals("60", result.retryAfter)
                assertEquals(UploadDecision.RETRY, UploadDecision.classify(result.code, result.body))
                assertTrue(file.isFile)
            }
            for (case in listOf("before", "lost")) {
                assertTrue(runCatching { exchange(case) }.exceptionOrNull() is IOException)
                assertTrue(file.isFile)
            }
            val invalid = exchange("expired")
            assertEquals(UploadDecision.STOP, UploadDecision.classify(invalid.code, invalid.body))
            val receipt = exchange("again")
            assertEquals(UploadDecision.ACCEPT, UploadDecision.classify(receipt.code, receipt.body))
            assertTrue(file.isFile)
        } finally {
            if (file.exists()) check(file.delete())
        }
    }
}
