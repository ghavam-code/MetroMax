package ir.metromax.data.reference

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Only a compatible authenticated file can replace the matching offline asset. */
class AssetPackageTest {
    private val payload = "example".toByteArray()
    private val digest = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
    private val header = "metromax-asset-v1|guide/stories.json|77|4|162|7|$digest"

    private fun packet(): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use {
            it.writeInt(header.length)
            it.writeBytes(header)
            it.write(ByteArray(64))
            it.write(payload)
        }
        return buffer.toByteArray()
    }

    private fun read(bytes: ByteArray, network: Long = 77, app: Int = 162, trusted: Boolean = true) =
        AssetPackage.read(bytes.inputStream(), "guide/stories.json", network, app) { text, _ ->
            trusted && text == header
        }

    @Test fun compatiblePayload() = assertArrayEquals(payload, read(packet()).payload)

    @Test fun rejectsWrongNetworkAndMinimumVersion() {
        assertThrows(IllegalArgumentException::class.java) { read(packet(), network = 78) }
        assertThrows(IllegalArgumentException::class.java) { read(packet(), app = 161) }
    }

    @Test fun rejectsBadSignatureAndChecksum() {
        assertThrows(IllegalArgumentException::class.java) { read(packet(), trusted = false) }
        assertThrows(IllegalArgumentException::class.java) { read(packet().also { it[it.lastIndex] = 0 }) }
    }

    @Test fun rejectsPartialOrExtraData() {
        val bytes = packet()
        assertThrows(java.io.EOFException::class.java) { read(bytes.copyOf(bytes.size - 1)) }
        assertThrows(IllegalArgumentException::class.java) { read(bytes + 0.toByte()) }
    }
}
