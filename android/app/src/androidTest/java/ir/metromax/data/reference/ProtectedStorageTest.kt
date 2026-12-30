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
                assertTrue(runCatching { RecordingVault.copy(file, ByteArrayOutputStream()) }.isFailure)
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
