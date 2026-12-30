package ir.metromax.data.reference

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.data.crypto.EncryptedDatabases
import ir.metromax.data.journal.RecordingVault
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

/** Exercise real SQLCipher and Android Keystore using only disposable fixtures. */
class ProtectedStorageTest {
    private val app: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun sixCollectionsRoundTrip() {
        val dir = Files.createTempDirectory(app.cacheDir.toPath(), "structured").toFile()
        fun source(name: String) = app.assets.open(name).use { it.readBytes() }
        try {
            StructuredAssets.install(app, dir, ::source)
            assertFalse(EncryptedDatabases.isPlain(StructuredAssets.path(dir)))
            val parser = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            val guide = ir.metromax.data.guide.GuideData.serializer()
            val all = parser.decodeFromString(guide, source("guide/attractions.json").decodeToString())
            for (id in listOf(105407, 105409, 52)) {
                val part = StructuredAssets.read(app, dir, "guide/attractions.json", id)
                val single = parser.decodeFromString(guide, part.decodeToString())
                assertEquals(all.placesOf(id), single.places)
                assertEquals(all.facilitiesOf[all.logicalOf(id)].orEmpty(), single.facilities)
            }
            for (name in StructuredAssets.names) {
                val before = source(name).decodeToString()
                val after = StructuredAssets.read(app, dir, name).decodeToString()
                if (name.endsWith(".json")) {
                    assertEquals(Json.parseToJsonElement(before), Json.parseToJsonElement(after))
                } else assertEquals(before.removePrefix("\uFEFF").lines().filter(String::isNotBlank), after.lines().filter(String::isNotBlank))
            }
        } finally {
            if (dir.deleteRecursively()) EncryptedDatabases.forgetSupplement(app, StructuredAssets.path(dir))
        }
    }

    /** Read a synthetic recording as the shell UID on a disposable emulator, never a personal phone. */
    @Test fun externalReader() {
        org.junit.Assume.assumeTrue(ir.metromax.BuildConfig.ADMIN_EDITION &&
            android.os.Build.MODEL.contains("sdk") &&
            InstrumentationRegistry.getArguments().getString("syntheticShare") == "true")
        val dir = ir.metromax.data.journal.RecordingFiles(app).dir
        check(dir.isDirectory || dir.mkdirs())
        val file = File(dir, "test-${java.util.UUID.randomUUID()}.json")
        val fixture = "abcdefgh".repeat(20000).encodeToByteArray()
        val authority = "${app.packageName}.recordings"
        val uri = androidx.core.content.FileProvider.getUriForFile(app, authority, file)
        val flag = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun read() = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("content read --uri $uri")
        ).use { it.readBytes() }
        try {
            RecordingVault.write(file) { it.write(fixture) }
            app.grantUriPermission("com.android.shell", uri, flag)
            assertArrayEquals(fixture, read())
            file.writeBytes(file.readBytes().dropLast(1).toByteArray())
            assertEquals(0, read().size)
        } finally {
            app.revokeUriPermission(uri, flag)
            Files.deleteIfExists(file.toPath())
        }
    }

    @Test fun recordingMigrationAndTamper() {
        val dir = Files.createTempDirectory(app.cacheDir.toPath(), "recording").toFile()
        try {
            val fixture = """{"marker":"${"test".repeat(50000)}"}""".encodeToByteArray()
            val legacy = File(dir, "legacy.json").apply { writeBytes(fixture) }
            RecordingVault.migrate(dir)
            val fresh = File(dir, "fresh.json")
            RecordingVault.write(fresh) { it.write(fixture) }
            for (file in listOf(legacy, fresh)) {
                assertFalse(file.readBytes().decodeToString().contains("testtesttest"))
                val out = ByteArrayOutputStream()
                RecordingVault.copy(file, out)
                assertArrayEquals(fixture, out.toByteArray())
                file.writeBytes(file.readBytes().apply { this[lastIndex] = (last().toInt() xor 1).toByte() })
                val receiver = ByteArrayOutputStream()
                assertTrue(runCatching { RecordingVault.copy(file, receiver) }.isFailure)
                assertEquals(0, receiver.size())
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
