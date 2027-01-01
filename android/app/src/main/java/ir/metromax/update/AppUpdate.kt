package ir.metromax.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import ir.metromax.BuildConfig
import ir.metromax.online.ServerApi
import ir.metromax.online.ServerResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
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
) {
    /** Only a higher version over https with a full checksum is offered (never a downgrade). */
    fun usableOver(installedCode: Int): Boolean =
        versionCode > installedCode && url.startsWith("https://") && sha256.length == 64 && sha256.all { it in "0123456789abcdefABCDEF" }

    companion object {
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
    /** True when a static JSON URL is baked in, or when the online DB can answer app_latest_release. */
    val configured: Boolean
        get() = BuildConfig.UPDATE_MANIFEST_URL.startsWith("https://") ||
            ir.metromax.online.OnlineDatabase.configured

    suspend fun check(): UpdateCheck = withContext(Dispatchers.IO) {
        val info = when {
            BuildConfig.UPDATE_MANIFEST_URL.startsWith("https://") -> fromManifestUrl()
            ir.metromax.online.OnlineDatabase.configured -> fromAppRelease()
            else -> null
        }
        when {
            !configured -> UpdateCheck.NotConfigured
            info == null -> UpdateCheck.Failed
            info.usableOver(BuildConfig.VERSION_CODE) -> UpdateCheck.Available(info)
            else -> UpdateCheck.UpToDate
        }
    }

    private fun fromManifestUrl(): UpdateInfo? {
        val text = runCatching {
            open(BuildConfig.UPDATE_MANIFEST_URL).run {
                try {
                    inputStream.bufferedReader().use { it.readText().take(MAX_MANIFEST_CHARS) }
                } finally {
                    disconnect()
                }
            }
        }.getOrNull() ?: return null
        return UpdateInfo.parse(text)
    }

    /** Newest row of app_release with a usable https URL and checksum (function app_latest_release). */
    private suspend fun fromAppRelease(): UpdateInfo? {
        val reply = ServerApi.call("app_latest_release", buildJsonObject {})
        val o = (reply as? ServerResult.Ok)?.value as? JsonObject ?: return null
        val code = o["version_code"]?.jsonPrimitive?.intOrNull ?: return null
        val name = o["version_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val url = o["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val sha = o["sha256"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val notes = o["notes"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (name.isEmpty() || url.isEmpty() || sha.length != 64) return null
        return UpdateInfo(code, name, url, sha, notes)
    }

    /** Downloads [info] and checks it; null when anything is off (the file is then deleted). */
    suspend fun download(info: UpdateInfo, onProgress: (Float) -> Unit): File? =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "update-${info.versionCode}.apk")
            val ok = runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                val conn = open(info.url)
                try {
                    val total = conn.contentLengthLong
                    var done = 0L
                    conn.inputStream.use { input ->
                        file.outputStream().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                done += n
                                if (done > MAX_APK_BYTES) error("too large")
                                out.write(buffer, 0, n)
                                digest.update(buffer, 0, n)
                                if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
                val hex = digest.digest().joinToString("") { "%02x".format(it) }
                hex.equals(info.sha256, ignoreCase = true) && isThisAppNewer(file, info)
            }.getOrDefault(false)
            if (ok) file else {
                file.delete(); null
            }
        }

    /** The file is this app (same package) and newer than the installed one. */
    private fun isThisAppNewer(file: File, info: UpdateInfo): Boolean {
        val archive = context.packageManager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return false
        val code = archive.longVersionCode
        if (archive.packageName != context.packageName || code <= BuildConfig.VERSION_CODE ||
            code != info.versionCode.toLong() || archive.versionName != info.versionName) return false
        val signer = archive.signingInfo?.apkContentsSigners?.singleOrNull() ?: return false
        return context.packageManager.hasSigningCertificate(
            context.packageName, signer.toByteArray(), PackageManager.CERT_INPUT_RAW_X509
        )
    }

    /** Android asks once whether this app may install apps; false = that screen was opened instead. */
    fun install(file: File): Boolean {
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
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MetroMax/${BuildConfig.VERSION_NAME}")
        }
    }

    private companion object {
        const val MAX_MANIFEST_CHARS = 4_000
        const val MAX_APK_BYTES = 200L * 1024 * 1024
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
