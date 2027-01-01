package ir.metromax.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import ir.metromax.BuildConfig
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The newest published version, as the update address describes it (a small JSON file on the app's own
 * server): `{"version_code": 16, "version_name": "1.1.13", "url": "https://.../MetroMax-1.1.13.apk",
 * "sha256": "<hex of the file>", "notes": "..."}`.
 */
@Serializable
data class UpdateInfo(
    @SerialName("version_code") val versionCode: Int,
    @SerialName("version_name") val versionName: String,
    val url: String,
    val sha256: String,
    val notes: String = "",
    @SerialName("size_bytes") val size: Long = 0,
    @SerialName("package_name") val packageName: String = "",
) {
    /** Only a higher version over https with a full checksum is offered (never a downgrade). */
    fun usableOver(installedCode: Int): Boolean =
        versionCode > installedCode && url.startsWith("https://") && sha256.length == 64 && sha256.all { it in "0123456789abcdefABCDEF" }

    fun official(): Boolean = packageName == "ir.metromax" && size in 1..MAX_SIZE &&
        versionCode > 0 && ir.metromax.online.VersionReminder.code(versionName) != null &&
        usableOver(0) && url == "https://metromaxiran.ir/download/MetroMax-$versionName-${sha256.take(16).lowercase()}.apk"

    companion object {
        const val MAX_SIZE = 200L * 1024 * 1024
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): UpdateInfo? =
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

sealed interface UpdateCheck {
    /** No update address in this build yet (no server). */
    data object NotConfigured : UpdateCheck
    data object UpToDate : UpdateCheck
    data class Available(val info: UpdateInfo) : UpdateCheck
    data object Failed : UpdateCheck
}

/**
 * Finds, downloads, checks and hands a new version to Android's installer. The file must match the
 * published checksum, be this very app and be newer; Android itself then refuses any file that is not
 * signed with the same key as the installed app.
 */
class AppUpdater(private val context: Context) {
    suspend fun manifest(): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = open("https://metromaxiran.ir/update.json")
            try {
                require(conn.responseCode == 200)
                conn.inputStream.bufferedReader().use { reader ->
                    val text = StringBuilder()
                    while (true) {
                        val ch = reader.read()
                        if (ch < 0) break
                        require(text.length < MAX_MANIFEST_CHARS)
                        text.append(ch.toChar())
                    }
                    UpdateInfo.parse(text.toString())?.takeIf { it.official() }
                }
            } finally { conn.disconnect() }
        }.getOrNull()
    }

    suspend fun check(): UpdateCheck {
        if (!UpdatePolicy.enabled) return UpdateCheck.NotConfigured
        val advertised = (context.applicationContext as ir.metromax.MetroApp)
            .container.baseSettings.settings.value.publishedVersion
        if (advertised == null) return UpdateCheck.NotConfigured
        val info = manifest() ?: return UpdateCheck.Failed
        if (advertised != info.versionName) return UpdateCheck.Failed
        return if (UpdatePolicy.newer(info)) UpdateCheck.Available(info) else UpdateCheck.UpToDate
    }

    private fun verified(file: File, info: UpdateInfo): Boolean {
        if (!file.isFile || file.length() != info.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val bytes = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val n = input.read(bytes)
                if (n < 0) break
                digest.update(bytes, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(info.sha256, true) &&
            isThisAppNewer(file, info)
    }

    suspend fun download(info: UpdateInfo, onProgress: suspend (Float) -> Unit): File? =
        withContext(Dispatchers.IO) {
            if (!UpdatePolicy.enabled || !UpdatePolicy.newer(info) || !downloadLock.tryLock()) return@withContext null
            try {
                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, "${info.sha256}.apk")
                val part = File(dir, "${info.sha256}.part.apk")
                if (verified(file, info)) return@withContext file
                if (part.length() == info.size && verified(part, info)) {
                    check(part.renameTo(file))
                    return@withContext file
                }
                if (part.length() >= info.size) check(part.delete())
                val offset = part.length()
                val conn = open(info.url)
                try {
                    conn.setRequestProperty("Accept-Encoding", "identity")
                    if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
                    val append = when (conn.responseCode) {
                        200 -> false
                        206 -> {
                            require(offset > 0 && conn.getHeaderField("Content-Range") ==
                                "bytes $offset-${info.size - 1}/${info.size}")
                            true
                        }
                        else -> return@withContext null
                    }
                    var done = if (append) offset else 0
                    require(dir.usableSpace > info.size - done)
                    conn.inputStream.use { input ->
                        java.io.FileOutputStream(part, append).use { out ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                done += n
                                require(done <= info.size)
                                out.write(buffer, 0, n)
                                onProgress(done.toFloat() / info.size)
                            }
                        }
                    }
                    if (done < info.size) return@withContext null
                } finally { conn.disconnect() }
                if (!verified(part, info)) {
                    part.delete()
                    return@withContext null
                }
                check(part.renameTo(file))
                file
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("Update", e.javaClass.simpleName)
                null
            } finally { downloadLock.unlock() }
        }

    /** The file is this app (same package) and newer than the installed one. */
    private fun isThisAppNewer(file: File, info: UpdateInfo): Boolean {
        val archive = context.packageManager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return false
        val code = archive.longVersionCode
        if (archive.packageName != context.packageName || code <= BuildConfig.VERSION_CODE ||
            code != info.versionCode.toLong() || archive.versionName != info.versionName) return false
        val signer = archive.signingInfo?.apkContentsSigners?.singleOrNull() ?: return false
        val installed = context.packageManager.getPackageInfo(context.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.singleOrNull()
        return signer == installed
    }

    /** Android asks once whether this app may install apps; false = that screen was opened instead. */
    suspend fun install(file: File, info: UpdateInfo): Boolean {
        if (!UpdatePolicy.enabled || !UpdatePolicy.newer(info)) return false
        if (!withContext(Dispatchers.IO) { runCatching { verified(file, info) }.getOrDefault(false) }) return false
        val app = context.applicationContext as ir.metromax.MetroApp
        val state = app.container.tracking.state.value
        if (state.trackingOn || state.surveyOn || state.alarmRinging || state.running ||
            app.container.baseSettings.settings.value.publishedVersion != info.versionName) return false
        if (!context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(
                    uri,
                    "application/vnd.android.package-archive"
                )
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
    }

    private fun open(address: String): HttpURLConnection {
        require(address.startsWith("https://")) { "https only" }
        return (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("User-Agent", "MetroMax/${BuildConfig.VERSION_NAME}")
        }
    }

    private companion object {
        const val MAX_MANIFEST_CHARS = 4_000
        val downloadLock = kotlinx.coroutines.sync.Mutex()
    }
}

/**
 * Is this the app as it was published? The signing certificate is compared with the one the build
 * knows ([BuildConfig.SIGNER_SHA256]); a changed or re-packed copy is signed by someone else and is
 * refused. (No check on a build without that value.)
 */
object Integrity {
    fun genuine(context: Context): Boolean {
        if (BuildConfig.DEBUG) return true
        val expected = BuildConfig.SIGNER_SHA256.replace(":", "").lowercase()
        if (expected.isEmpty()) return false
        val actual = signerSha256(context) ?: return false
        return actual == expected
    }

    fun signerSha256(context: Context): String? = runCatching {
        val pm = context.packageManager
        val info = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES
        ).signingInfo ?: return null
        val signatures =
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        val first = signatures?.firstOrNull() ?: return null
        MessageDigest.getInstance("SHA-256").digest(first.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }.getOrNull()
}
