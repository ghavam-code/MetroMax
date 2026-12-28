package ir.metromax.data.reference

import java.security.MessageDigest

/**
 * A Keystore-sealed list of ciphertext hashes so a later start can trust a complete offline set
 * without decrypting every supplement again. Opening a file still authenticates that one payload.
 */
internal object OfflineReceipt {
    private const val FORMAT = "metromax-offline-receipt-v2"

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Bound memory while checking encrypted map files on cold startup. */
    fun sha256(input: java.io.InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val block = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(block)
            if (count < 0) break
            digest.update(block, 0, count)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Keep the live reader, rollback generation and at most one interrupted newer transfer. */
    fun retained(active: Long, previous: Long?, pinned: Long?, versions: List<Long>): Set<Long> =
        setOfNotNull(active, previous, pinned, versions.filter { it > active }.maxOrNull())

    fun encode(version: Long, hashes: Map<String, String>): String {
        require(version > 0 && hashes.isNotEmpty())
        return buildString {
            append(FORMAT).append('|').append(version)
            hashes.toSortedMap().forEach { (name, hash) ->
                require(name.isNotBlank() && hash.matches(HASH))
                append('|').append(name).append('=').append(hash)
            }
        }
    }

    fun matches(text: String, version: Long, hashes: Map<String, String>): Boolean {
        val parts = text.split('|')
        if (parts.size != hashes.size + 2 || parts[0] != FORMAT || parts[1] != version.toString()) return false
        val seen = mutableMapOf<String, String>()
        for (part in parts.drop(2)) {
            val split = part.split('=', limit = 2)
            if (split.size != 2 || split[0] in seen) return false
            seen[split[0]] = split[1]
        }
        return seen == hashes
    }

    private val HASH = Regex("[0-9a-f]{64}")
}
