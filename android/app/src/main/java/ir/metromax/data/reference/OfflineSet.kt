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
    private val maps = City.entries.flatMap { listOf(it.map.roadsAsset, it.map.bordersAsset) }.toSet()
    val names = StructuredAssets.names + maps
    private val imported = mutableSetOf<Long>()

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
        for (name in maps) {
            val path = file(context, version, name)
            if (!path.isFile || path.length() !in 1L..(MAX_FILE + 64L)) return null
            found[name] = path.inputStream().use { OfflineReceipt.sha256(it) }
        }
        return found
    }

    private fun receiptHolds(context: Context, version: Long): Boolean {
        val path = receiptFile(context, version)
        if (!path.isFile || path.length() !in 1L..MAX_RECEIPT) return false
        return try {
            val hashes = hashes(context, version) ?: return false
            OfflineReceipt.matches(SecretBox.openBytes(path.readBytes()).decodeToString(), version, hashes)
        } catch (e: Exception) {
            Log.w(TAG, "Offline receipt unreadable", e)
            false
        }
    }

    private fun writeReceipt(context: Context, version: Long, hashes: Map<String, String>, path: File = receiptFile(context, version)) {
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
        if (name in StructuredAssets.names && imported(context, version)) return true
        if (!path.isFile) return false
        return try {
            read(path, version, name)
            true
        } catch (e: Exception) {
            checked.remove(version)
            Log.w(TAG, "Repair required for $name", e)
            false
        }
    }

    /** A separate sealed digest keeps a healthy database usable while a map is being repaired. */
    private fun imported(context: Context, version: Long): Boolean {
        if (version in imported) return true
        val folder = dir(context, version)
        val db = StructuredAssets.path(folder)
        val receipt = File(folder, STRUCTURED)
        if (!db.isFile || receipt.length() !in 1L..MAX_RECEIPT) return false
        return try {
            val hash = db.inputStream().use { OfflineReceipt.sha256(it) }
            if (!OfflineReceipt.matches(SecretBox.openBytes(receipt.readBytes()).decodeToString(),
                    version, mapOf(STRUCTURED to hash))) return false
            StructuredAssets.read(context, folder, "database/brt_platforms.csv")
            imported.add(version)
            true
        } catch (error: Exception) {
            Log.w(TAG, "Structured receipt unavailable: ${error.javaClass.simpleName}")
            false
        }
    }

    /** Old installations can migrate offline. Never retire staging until the new database reopens. */
    private fun prepare(context: Context, version: Long): Boolean {
        val folder = dir(context, version)
        if (!imported(context, version)) {
            if (!StructuredAssets.names.all { file(context, version, it).isFile }) return false
            StructuredAssets.install(context, folder) { name -> read(file(context, version, name), version, name).payload }
            val hash = StructuredAssets.path(folder).inputStream().use { OfflineReceipt.sha256(it) }
            writeReceipt(context, version, mapOf(STRUCTURED to hash), File(folder, STRUCTURED))
            if (!imported(context, version)) return false
        }
        for (name in StructuredAssets.names) {
            val staged = file(context, version, name)
            if (staged.exists() && !staged.delete()) Log.w(TAG, "Staging cleanup deferred")
        }
        return true
    }

    /** A receipt can bind only the exact ciphertext that passed GCM, signature and payload checks. */
    @Synchronized
    fun complete(context: Context, version: Long): Boolean {
        if (version in checked) return true
        try {
            if (!prepare(context, version)) return false
        } catch (error: Exception) {
            Log.w(TAG, "Import deferred: ${error.javaClass.simpleName}")
            return false
        }
        if (!receiptHolds(context, version)) {
            val verified = mutableMapOf<String, String>()
            for (name in maps) {
                val path = file(context, version, name)
                if (!path.isFile || path.length() !in 1L..(MAX_FILE + 64L)) return false
                try {
                    val sealed = path.readBytes()
                    verify(SecretBox.openBytes(sealed), version, name)
                    verified[name] = OfflineReceipt.sha256(sealed)
                } catch (e: Exception) {
                    Log.w(TAG, "Offline set requires repair: $name", e)
                    return false
                }
            }
            writeReceipt(context, version, verified)
        }
        checked.add(version)
        return true
    }

    /** Download verification alone must never rebind a running reader to a newer network. */
    @Synchronized
    fun ready(context: Context, version: Long): Boolean {
        if (pinned != null && pinned != version) return false
        if (!complete(context, version)) return false
        pinned = version
        return true
    }

    @Synchronized
    fun open(context: Context, name: String, station: Int? = null): InputStream {
        val v = pinned ?: ReferenceDatabase.installedVersion(context)?.takeIf { ready(context, it) }
            ?: throw IOException("Reference activation required")
        try {
            if (name in StructuredAssets.names) return StructuredAssets.read(context, dir(context, v), name, station).inputStream()
            return read(file(context, v, name), v, name).payload.inputStream()
        } catch (e: Exception) {
            checked.remove(v)
            imported.remove(v)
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
        checked.remove(version)
        Files.deleteIfExists(receiptFile(context, version).toPath())
    }

    /** Drop generations older than the active one. A newer unfinished download stays for retry. */
    @Synchronized
    fun retain(context: Context, active: Long) {
        val root = File(context.noBackupFilesDir, "offline-set")
        val folders = root.listFiles().orEmpty().mapNotNull { it.name.toLongOrNull() }
        val keep = OfflineReceipt.retained(active, ReferenceDatabase.previousVersion(context), pinned, folders)
        for (version in folders - keep) {
            checked.remove(version)
            imported.remove(version)
            val folder = dir(context, version)
            if (!folder.deleteRecursively()) Log.w(TAG, "Offline cleanup deferred")
            else ir.metromax.data.crypto.EncryptedDatabases.forgetSupplement(context, StructuredAssets.path(folder))
        }
    }

    private const val MAX_RECEIPT = 8192L
    private const val TAG = "OfflineSet"
    private const val RECEIPT = "receipt"
    private const val STRUCTURED = "structured-v1"
}
