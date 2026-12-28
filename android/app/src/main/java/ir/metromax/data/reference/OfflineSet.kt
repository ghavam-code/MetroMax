package ir.metromax.data.reference

import android.content.Context
import android.util.Log
import ir.metromax.BuildConfig
import ir.metromax.model.City
import ir.metromax.security.SecretBox
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Release has no plaintext seed. Only the SQLCipher activation pointer makes a complete set visible. */
internal object OfflineSet {
    const val MAX_FILE = 8 * 1024 * 1024 + 1024
    val names = setOf(
        "guide/attractions.json", "guide/stories.json", "station_search_aliases.csv",
        "database/brt_platforms.csv", "database/brt_transfers.csv", "database/brt_legacy_ids.csv"
    ) + City.entries.flatMap { listOf(it.map.roadsAsset, it.map.bordersAsset) }

    private var pinned: Long? = null
    private val checked = mutableSetOf<Long>()

    private fun dir(context: Context, version: Long) =
        File(context.noBackupFilesDir, "offline-set/$version")

    private fun file(context: Context, version: Long, name: String): File {
        require(version > 0 && name in names)
        return File(dir(context, version), name)
    }

    private fun receiptFile(context: Context, version: Long) = File(dir(context, version), RECEIPT)

    private fun verify(bytes: ByteArray, version: Long, name: String) =
        AssetPackage.read(bytes.inputStream(), name, version, BuildConfig.VERSION_CODE)

    private fun read(path: File, version: Long, name: String): AssetPackage {
        require(path.length() in 1L..(MAX_FILE + 64L))
        return verify(SecretBox.openBytes(path.readBytes()), version, name)
    }

    private fun hashes(context: Context, version: Long): Map<String, String>? {
        val found = mutableMapOf<String, String>()
        for (name in names) {
            val path = file(context, version, name)
            if (!path.isFile || path.length() !in 1L..(MAX_FILE + 64L)) return null
            found[name] = OfflineReceipt.sha256(path.readBytes())
        }
        return found
    }

    private fun receiptHolds(context: Context, version: Long): Boolean {
        val path = receiptFile(context, version)
        if (!path.isFile) return false
        val hashes = hashes(context, version) ?: return false
        return try {
            OfflineReceipt.matches(SecretBox.openBytes(path.readBytes()).decodeToString(), version, hashes)
        } catch (e: Exception) {
            Log.w(TAG, "Offline receipt unreadable", e)
            false
        }
    }

    private fun writeReceipt(context: Context, version: Long) {
        val hashes = hashes(context, version) ?: return
        val path = receiptFile(context, version)
        val dir = requireNotNull(path.parentFile)
        check(dir.mkdirs() || dir.isDirectory)
        val temp = File.createTempFile("receipt", ".tmp", dir)
        try {
            temp.outputStream().use {
                it.write(SecretBox.sealBytes(OfflineReceipt.encode(version, hashes).toByteArray()))
                it.fd.sync()
            }
            Files.move(temp.toPath(), path.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp.toPath())
        }
    }

    /** Resume only at authenticated file boundaries, including after a lost Keystore key. */
    @Synchronized
    fun present(context: Context, version: Long, name: String): Boolean {
        val path = file(context, version, name)
        if (!path.isFile) return false
        if (receiptHolds(context, version)) return true
        return try {
            read(path, version, name)
            true
        } catch (e: Exception) {
            checked.remove(version)
            Log.w(TAG, "Repair required for $name", e)
            false
        }
    }

    /** Called on IO before opening the database. Authenticate each file once per process. */
    @Synchronized
    fun ready(context: Context, version: Long): Boolean {
        if (version !in checked) {
            val intact = receiptHolds(context, version) || names.all { present(context, version, it) }
            if (!intact) return false
            if (!receiptHolds(context, version)) writeReceipt(context, version)
            checked.add(version)
        }
        if (pinned == null) pinned = version
        retain(context, version)
        return true
    }

    @Synchronized
    fun open(context: Context, name: String): InputStream {
        val v = pinned ?: ReferenceDatabase.installedVersion(context)?.takeIf { ready(context, it) }
            ?: throw IOException("Reference activation required")
        try {
            return read(file(context, v, name), v, name).payload.inputStream()
        } catch (e: Exception) {
            checked.remove(v)
            receiptFile(context, v).delete()
            throw IOException("Invalid offline asset: $name", e)
        }
    }

    /** Verify before writing. A failed transfer leaves previously verified ciphertext intact. */
    @Synchronized
    fun save(context: Context, version: Long, name: String, bytes: ByteArray) {
        val path = file(context, version, name)
        require(bytes.size in 1..MAX_FILE)
        verify(bytes, version, name)
        val dir = requireNotNull(path.parentFile)
        check(dir.mkdirs() || dir.isDirectory)
        val temp = File.createTempFile("sealed", ".tmp", dir)
        try {
            temp.outputStream().use {
                it.write(SecretBox.sealBytes(bytes))
                it.fd.sync()
            }
            check(SecretBox.openBytes(temp.readBytes()).contentEquals(bytes))
            Files.move(temp.toPath(), path.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp.toPath())
        }
        receiptFile(context, version).delete()
        if (names.all { file(context, version, it).isFile }) writeReceipt(context, version)
    }

    /** Drop generations older than the active one. A newer unfinished download stays for retry. */
    @Synchronized
    fun retain(context: Context, active: Long) {
        val root = File(context.noBackupFilesDir, "offline-set")
        root.listFiles().orEmpty().forEach { folder ->
            val version = folder.name.toLongOrNull() ?: return@forEach
            if (version < active) folder.deleteRecursively()
        }
    }

    private const val TAG = "OfflineSet"
    private const val RECEIPT = "receipt"
}
