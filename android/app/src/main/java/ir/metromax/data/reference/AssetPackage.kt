package ir.metromax.data.reference

import ir.metromax.security.Signatures
import java.io.DataInputStream
import java.io.InputStream
import java.security.MessageDigest

/** A signed supplement belongs to exactly one network version and one bundled asset path. */
internal data class AssetPackage(val version: Long, val payload: ByteArray) {
    companion object {
        private const val FORMAT = "metromax-asset-v1"
        private const val HEADER_LIMIT = 512
        private const val MAX_BYTES = 8 * 1024 * 1024
        private const val SIGNATURE_BYTES = 64
        private const val FIELD_COUNT = 7

        /** Check the bounded header before allocating the payload. Reject trailing and truncated data. */
        fun read(
            stream: InputStream,
            name: String,
            network: Long,
            appVersion: Int,
            verify: (String, String) -> Boolean = { text, signature -> Signatures.verify(text, signature) },
        ): AssetPackage {
            val input = DataInputStream(stream)
            val size = input.readInt()
            require(size in 1..HEADER_LIMIT)
            val text = ByteArray(size).also(input::readFully).decodeToString(throwOnInvalidSequence = true)
            val fields = text.split('|')
            require(fields.size == FIELD_COUNT && fields[0] == FORMAT && fields[1] == name)
            require(fields[2].toLong() == network && network > 0)
            val version = fields[3].toLong()
            require(version > 0 && fields[4].toInt() in 1..appVersion)
            val length = fields[5].toInt()
            require(length in 1..MAX_BYTES)
            val signature = ByteArray(SIGNATURE_BYTES).also(input::readFully)
            require(verify(text, signature.joinToString("") { "%02x".format(it) }))
            val payload = ByteArray(length).also(input::readFully)
            require(input.read() == -1)
            val digest = MessageDigest.getInstance("SHA-256").digest(payload)
            require(MessageDigest.isEqual(digest, Signatures.hex(fields[6])))
            return AssetPackage(version, payload)
        }
    }
}
