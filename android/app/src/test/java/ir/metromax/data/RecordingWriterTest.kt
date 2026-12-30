package ir.metromax.data

import ir.metromax.data.journal.RecordingWriter
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.Executors
import org.junit.Assert.*
import org.junit.Test

class RecordingWriterTest {
    @Test fun exclusivityAndFailedWrites() {
        val dir = Files.createTempDirectory("recordings").toFile()
        val pool = Executors.newFixedThreadPool(2)
        try {
            val names = List(2) { RecordingWriter.name() }
            names.forEach { name ->
                val id = java.util.UUID.fromString(name.removePrefix("metromax-").removeSuffix(".json"))
                assertEquals("metromax-$id.json", name)
            }
            assertNotEquals(names.first(), names.last())
            val file = File(dir, names.first())
            assertThrows(IOException::class.java) {
                RecordingWriter.write(file) { it.write(1); throw IOException("full") }
            }
            assertTrue(dir.listFiles()!!.isEmpty())
            val results = (1..2).map { n ->
                pool.submit<Boolean> {
                    try {
                        RecordingWriter.write(file) { it.write(n) }
                        true
                    } catch (_: java.nio.file.FileAlreadyExistsException) { false }
                }
            }
            assertEquals(1, results.count { it.get() })
            val saved = file.readBytes()
            assertThrows(IOException::class.java) { RecordingWriter.write(file) { it.write(3) } }
            assertArrayEquals(saved, file.readBytes())
            assertEquals(listOf(file), dir.listFiles()!!.toList())
        } finally {
            pool.shutdownNow()
            dir.deleteRecursively()
        }
    }
}
