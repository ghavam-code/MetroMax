package ir.metromax.online

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReferenceIssueTest {
    @Test fun firstLaunchErrorsHaveDistinctRecoveryPaths() {
        assertEquals(ReferenceIssue.NETWORK, ServerResult.Offline.referenceIssue())
        assertEquals(ReferenceIssue.ACCOUNT, ServerResult.SessionEnded.referenceIssue())
        assertEquals(ReferenceIssue.ACCOUNT, ServerResult.Failed(403, "").referenceIssue())
        assertEquals(ReferenceIssue.SERVER, ServerResult.Failed(503, "").referenceIssue())
        assertEquals(ReferenceIssue.UNAVAILABLE, ServerResult.Ok(JsonNull).referenceIssue())
    }

    @Test fun unauthenticatedOrIncompatibleBundlesAreRejected() {
        fun reject(dataset: String = ReferenceUpdates.DATASET, have: Long = 0, min: Int = 1) {
            val answer = buildJsonObject {
                put("dataset", dataset)
                put("version", 10)
                put("min_app_version", min)
                put("checksum_sha256", "abc")
                put("signature", "00")
                put("data", "00")
            }
            assertThrows(IllegalArgumentException::class.java) {
                ReferenceUpdates.verifiedBundle(answer, have, 2)
            }
        }
        reject()
        reject(dataset = "other")
        reject(have = 10)
        reject(min = 3)
    }
}
