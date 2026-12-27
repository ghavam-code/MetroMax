package ir.metromax.data.reference

import android.content.Context
import android.util.Log
import ir.metromax.BuildConfig
import ir.metromax.security.SecretBox
import ir.metromax.model.City
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONObject

/** The process keeps one generation per asset. Private updates become visible on the next launch. */
internal object ReferenceAssets {
    private const val TAG = "ReferenceAssets"
    private const val FOLDER = "reference-assets"
    private const val MAX_FILE = 8 * 1024 * 1024 + 1024
    private val pinned = mutableMapOf<String, File?>()
    private var network: Long? = null

    /** Bind all asset reads to the same network even if a background refresh finishes during a trip. */
    @Synchronized
    private fun version(context: Context): Long {
        network?.let { return it }
        val value = if (BuildConfig.DEBUG) {
            context.assets.open("database/metro.meta.json").bufferedReader().use {
                JSONObject(it.readText()).getLong("data_version")
            }
        } else ReferenceDatabase.installedVersion(context) ?: return 0
        network = value
        return value
    }

    private fun directory(context: Context, name: String, network: Long): File {
        require(name in setOf("guide/attractions.json", "guide/stories.json", "station_search_aliases.csv",
            "database/brt_platforms.csv", "database/brt_transfers.csv", "database/brt_legacy_ids.csv") ||
            City.entries.any { it.map.roadsAsset == name || it.map.bordersAsset == name })
        return File(context.noBackupFilesDir, "$FOLDER/$network/$name")
    }

    private fun generations(dir: File) = dir.listFiles().orEmpty()
        .filter { it.name.toLongOrNull() != null }
        .sortedByDescending { it.name.toLong() }

    /** A corrupt update falls back to the last readable generation, then the offline APK. */
    private fun read(file: File, name: String, network: Long): AssetPackage? = try {
        require(file.length() in 1..MAX_FILE.toLong())
        val bytes = SecretBox.openBytes(file.readBytes())
        AssetPackage.read(bytes.inputStream(), name, network, BuildConfig.VERSION_CODE)
            .also { require(it.version.toString() == file.name) }
    } catch (error: Exception) {
        Log.w(TAG, "Asset unavailable: $name", error)
        null
    }

    /** Called by background readers only. Maps stay unopened until their city is requested. */
    @Synchronized
    fun open(context: Context, name: String): InputStream {
        if (!BuildConfig.DEBUG) return OfflineSet.open(context, name)
        val root = File(context.noBackupFilesDir, FOLDER)
        if (!root.isDirectory || (name in pinned && pinned[name] == null)) {
            pinned[name] = null
            return context.assets.open(name)
        }
        val network = version(context)
        val files = if (name in pinned) listOfNotNull(pinned[name])
            else generations(directory(context, name, network))
        for (file in files) {
            val item = read(file, name, network) ?: continue
            pinned[name] = file
            return item.payload.inputStream()
        }
        pinned[name] = null
        return context.assets.open(name)
    }

    /** Import completed private QA transfers at startup only. The running process retains the old generation. */
    fun importDebugInbox(context: Context) {
        if (!BuildConfig.DEBUG) return
        val inbox = File(context.cacheDir, "reference-inbox")
        for (file in inbox.listFiles().orEmpty()) {
            if (!file.isFile || file.extension != "mma") continue
            val name = file.nameWithoutExtension.replaceFirst('@', '/')
            try {
                file.inputStream().use { receive(context, name, it) }
            } catch (error: Exception) {
                Log.w(TAG, "Private asset rejected", error)
            } finally {
                if (!file.delete()) Log.w(TAG, "Could not remove private transfer")
            }
        }
    }

    /** Accept one private signed stream. Atomic rename leaves the last good copy intact on storage failure. */
    @Synchronized
    fun receive(context: Context, name: String, stream: InputStream) {
        check(BuildConfig.DEBUG)
        val network = version(context)
        val dir = directory(context, name, network)
        context.assets.open(name).close()
        val bytes = stream.readNBytesCompat()
        val item = AssetPackage.read(bytes.inputStream(), name, network, BuildConfig.VERSION_CODE)
        val old = generations(dir)
        require(old.none { it.name.toLong() >= item.version })
        val previous = old.firstOrNull { read(it, name, network) != null }
        if (name !in pinned) pinned[name] = previous
        check(dir.mkdirs() || dir.isDirectory)
        val temp = File.createTempFile("pending", ".tmp", dir)
        try {
            temp.outputStream().use {
                it.write(SecretBox.sealBytes(bytes))
                it.fd.sync()
            }
            check(SecretBox.openBytes(temp.readBytes()).contentEquals(bytes))
            Files.move(temp.toPath(), File(dir, item.version.toString()).toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp.toPath())
        }
        for (file in old.filterNot { it == previous }) {
            if (file != pinned[name] && !file.delete()) Log.w(TAG, "Could not retire old $name")
        }
    }

    /** Bound transport memory on Android 9 before trusting a declared length. */
    private fun InputStream.readNBytesCompat(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(out.size() + count <= MAX_FILE)
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }
}
