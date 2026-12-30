package ir.metromax.online

import android.content.Context
import android.util.Base64
import ir.metromax.data.reference.OfflineSet
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream

/** Keep each RPC comfortably below the API response limit, even for the largest city. */
internal object OfflineDelivery {
    private const val CHUNK = 1024 * 1024

    /** No partial file reaches disk. A stopped stream is retried from its first byte. */
    internal suspend fun assemble(length: Int, next: suspend (Int) -> ByteArray): ByteArray {
        require(length in 1..OfflineSet.MAX_FILE)
        val output = ByteArrayOutputStream(length)
        while (output.size() < length) {
            val chunk = next(output.size())
            require(chunk.size == minOf(CHUNK, length - output.size()))
            output.write(chunk)
        }
        return output.toByteArray()
    }

    /** The caller holds the network refresh mutex. The signed network is installed only after success. */
    suspend fun fetch(
        context: Context, token: String, version: Long,
        progress: (Float) -> Unit = {},
        chunk: suspend (JsonObject) -> ServerResult<JsonElement> = { ServerApi.call("verified_offline_chunk", it) },
    ): ReferenceIssue? {
        for ((index, name) in OfflineSet.names.withIndex()) {
            progress((index + 1f) / (OfflineSet.names.size + 1))
            if (OfflineSet.present(context, version, name)) continue
            suspend fun request(offset: Int) = chunk(buildJsonObject {
                put("p_token", token)
                put("p_network", version)
                put("p_name", name)
                put("p_offset", offset)
            })
            val first = request(0)
            if (first !is ServerResult.Ok) return first.referenceIssue()
            val header = first.value as? JsonObject ?: return ReferenceIssue.UNAVAILABLE
            val length = (header["size"] as? JsonPrimitive)?.intOrNull ?: return ReferenceIssue.INVALID
            try {
                val packageBytes = assemble(length) { offset ->
                    val part = if (offset == 0) header else {
                        val response = request(offset)
                        if (response !is ServerResult.Ok) throw TransferFailure(response.referenceIssue())
                        response.value as? JsonObject ?: throw TransferFailure(ReferenceIssue.UNAVAILABLE)
                    }
                    require(part["size"]?.jsonPrimitive?.intOrNull == length)
                    Base64.decode(requireNotNull(part["data"]).jsonPrimitive.content, Base64.DEFAULT)
                }
                OfflineSet.save(context, version, name, packageBytes)
            } catch (failure: TransferFailure) {
                return failure.issue
            } catch (invalid: IllegalArgumentException) {
                return ReferenceIssue.INVALID
            }
        }
        return if (OfflineSet.complete(context, version)) null else ReferenceIssue.INVALID
    }

    private class TransferFailure(val issue: ReferenceIssue) : Exception()
}
