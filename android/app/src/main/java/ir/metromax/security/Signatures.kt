package ir.metromax.security

import com.google.crypto.tink.subtle.Ed25519Verify
import java.security.GeneralSecurityException

/**
 * Checks what the server or the owner signed (reference bundles, the subscription) with MetroMax's Ed25519 key
 * (tools/publish/signing.py). Only the public half is here; a copy of the app cannot sign anything.
 */
object Signatures {
    private const val PUBLIC_KEY =
        "f867884ce8690d37f419f4c719e5bf6806801368d03fbdfe70716a1818e6ade5"

    /** Verifies server data with the published key unless a verifier key is explicitly supplied. */
    fun verify(message: String, signatureHex: String, publicKeyHex: String = PUBLIC_KEY): Boolean =
        try {
            Ed25519Verify(hex(publicKeyHex)).verify(
                hex(signatureHex),
                message.toByteArray(Charsets.UTF_8)
            )
            true
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }

    fun hex(text: String): ByteArray {
        require(text.length % 2 == 0) { "odd hex" }
        return ByteArray(text.length / 2) { i ->
            text.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
