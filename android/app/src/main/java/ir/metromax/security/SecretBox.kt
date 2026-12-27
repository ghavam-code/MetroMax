package ir.metromax.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps small secrets (the account token) encrypted with a key that never leaves the phone's Android Keystore: the
 * stored text is useless when copied to another phone or read from a backup. AES-GCM, a fresh IV per value.
 */
object SecretBox {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "metromax-secrets"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128

    fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(sealed, Base64.NO_WRAP) + ":" + cipher.iv.size
    }

    /** Null when the value cannot be opened (another key, damaged): the caller treats it as never stored. */
    fun open(stored: String): String? = runCatching {
        val (data, ivSize) = stored.split(':')
            .let { Base64.decode(it[0], Base64.NO_WRAP) to it[1].toInt() }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, data, 0, ivSize))
        String(cipher.doFinal(data, ivSize, data.size - ivSize), Charsets.UTF_8)
    }.getOrNull()

    /** Authenticate a binary supplement without a second, Base64-encoded copy in memory. */
    internal fun sealBytes(bytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + cipher.doFinal(bytes)
    }

    /** Refuse modified ciphertext before any guide or map parser can consume it. */
    internal fun openBytes(bytes: ByteArray): ByteArray {
        val size = bytes.first().toInt()
        require(size > 0 && size + 1 < bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 1, size))
        return cipher.doFinal(bytes, size + 1, bytes.size - size - 1)
    }

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }
}
