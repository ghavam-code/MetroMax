package ir.metromax.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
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

    enum class Status { READY, TEMPORARY, LOST }

    data class Opened(val status: Status, val plain: String? = null)

    /** Null when the value cannot be opened (another key, damaged): the caller treats it as never stored. */
    fun open(stored: String): String? = openStatus(stored).plain

    /**
     * Distinguishes a Keystore that is briefly unavailable from a value that can never be opened.
     * Callers that keep a session must not treat [Status.TEMPORARY] as a missing token.
     */
    fun openStatus(stored: String): Opened = try {
        val existing = existingKey() ?: return Opened(Status.LOST)
        val (data, ivSize) = stored.split(':')
            .let { Base64.decode(it[0], Base64.NO_WRAP) to it[1].toInt() }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, existing, GCMParameterSpec(TAG_BITS, data, 0, ivSize))
        Opened(Status.READY, String(cipher.doFinal(data, ivSize, data.size - ivSize), Charsets.UTF_8))
    } catch (error: Exception) {
        Opened(if (lost(error)) Status.LOST else Status.TEMPORARY)
    }

    private fun lost(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            when (current) {
                is AEADBadTagException, is BadPaddingException, is IllegalArgumentException,
                is IndexOutOfBoundsException, is UnrecoverableKeyException,
                is KeyPermanentlyInvalidatedException,
                -> return true
            }
            current = current.cause
        }
        return false
    }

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
        cipher.init(Cipher.DECRYPT_MODE, existingKey() ?: error("secret key missing"), GCMParameterSpec(TAG_BITS, bytes, 1, size))
        return cipher.doFinal(bytes, size + 1, bytes.size - size - 1)
    }

    @Synchronized
    private fun existingKey(): SecretKey? {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        return store.getKey(ALIAS, null) as? SecretKey
    }

    @Synchronized
    private fun key(): SecretKey {
        existingKey()?.let { return it }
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
