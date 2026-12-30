package ir.metromax.data.journal

import android.util.Log
import ir.metromax.security.SecretBox
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestOutputStream
import java.security.MessageDigest

/** Individually authenticated blocks bound to the immutable recording name, order and end marker. */
internal object RecordingVault {
    private const val MAGIC = 0x4D4D5201
    private const val BLOCK = 64 * 1024
    private const val HASH = 32
    private const val HEADER = HASH + Int.SIZE_BYTES
    private const val OVERHEAD = 64

    private fun identity(file: File) = MessageDigest.getInstance("SHA-256").digest(file.name.encodeToByteArray())

    /** The temporary export only ever contains ciphertext. */
    fun write(file: File, encode: (OutputStream) -> Unit) =
        RecordingWriter.write(file) { seal(file, it, encode) }

    private fun seal(file: File, output: OutputStream, encode: (OutputStream) -> Unit) {
        val out = DataOutputStream(output)
        out.writeInt(MAGIC)
        val id = identity(file)
        var index = 0
        val blocks = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()))
            override fun write(bytes: ByteArray, off: Int, len: Int) {
                var pos = 0
                while (pos < len) {
                    val size = minOf(BLOCK, len - pos)
                    block(bytes, off + pos, size)
                    pos += size
                }
            }
            fun block(bytes: ByteArray, offset: Int, size: Int) {
                val data = ByteBuffer.allocate(HEADER + size).put(id).putInt(index++).put(bytes, offset, size)
                val sealed = SecretBox.sealBytes(data.array())
                out.writeInt(sealed.size)
                out.write(sealed)
            }
        }
        val buffer = blocks.buffered(BLOCK)
        encode(buffer)
        buffer.flush()
        blocks.block(byteArrayOf(), 0, 0)
    }

    private val discard = object : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    /** Authenticate through the end marker before delivering any plaintext, using bounded buffers. */
    fun copy(file: File, out: OutputStream) {
        convert(file)
        unpack(file, file, discard)
        unpack(file, file, out)
    }

    private fun unpack(source: File, original: File, out: OutputStream) {
        val id = identity(original)
        DataInputStream(source.inputStream().buffered()).use { input ->
            require(input.readInt() == MAGIC)
            var index = 0
            while (true) {
                val length = input.readInt()
                require(length in HEADER..(BLOCK + HEADER + OVERHEAD))
                val bytes = SecretBox.openBytes(ByteArray(length).also { input.readFully(it) })
                val header = ByteBuffer.wrap(bytes)
                require(ByteArray(HASH).also { header.get(it) }.contentEquals(id) && header.int == index++)
                if (!header.hasRemaining()) {
                    require(input.read() == -1)
                    break
                }
                out.write(bytes, HEADER, bytes.size - HEADER)
            }
        }
    }

    /** Retry independently after interruption or unavailable Keystore. Never discard an unreadable original. */
    fun migrate(dir: File) {
        for (file in dir.listFiles().orEmpty().filter { it.extension == "json" }) {
            try {
                convert(file)
            } catch (error: Exception) {
                Log.w("RecordingVault", "Migration deferred: ${error.javaClass.simpleName}")
            }
        }
    }

    @Synchronized
    private fun convert(file: File) {
        if (DataInputStream(file.inputStream()).use { it.readInt() } == MAGIC) return
        require(file.inputStream().use { it.read() } == '{'.code)
        val temp = File(file.parentFile, file.name + ".sealed")
        val expected = MessageDigest.getInstance("SHA-256")
        val actual = MessageDigest.getInstance("SHA-256")
        try {
            temp.outputStream().use { stream ->
                seal(file, stream) { target ->
                    file.inputStream().use { it.copyTo(DigestOutputStream(target, expected)) }
                }
                stream.fd.sync()
            }
            unpack(temp, file, DigestOutputStream(discard, actual))
            check(expected.digest().contentEquals(actual.digest()))
            Files.setLastModifiedTime(temp.toPath(), Files.getLastModifiedTime(file.toPath()))
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp.toPath())
        }
    }
}
