package ir.metromax.data.reference

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only the disposable emulator receives the private package. A process restart tests activation. */
class AssetDeliveryTest {
    @Test fun signedPrivateAsset() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("disposable") == "true")
        val target = instrumentation.targetContext
        val name = requireNotNull(args.getString("asset"))
        val source = File(target.cacheDir, "delivery.mma")
        val bytes = source.readBytes()
        val version = org.json.JSONObject(target.assets.open("database/metro.meta.json")
            .bufferedReader().use { it.readText() }).getLong("data_version")
        val item = AssetPackage.read(bytes.inputStream(), name, version, ir.metromax.BuildConfig.VERSION_CODE)
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = File(target.cacheDir, "isolated-delivery")
        }
        fun active() = ReferenceAssets.open(context, name).use { it.readBytes() }
        if (args.getString("reopen") == "true") {
            val stored = File(context.noBackupFilesDir, "reference-assets/$version/$name/${item.version}")
            check(stored.isFile)
            assertArrayEquals(item.payload, active())
            stored.writeBytes(byteArrayOf(0))
            assertArrayEquals(target.assets.open(name).use { it.readBytes() }, active())
            return
        }
        val original = active()
        assertThrows(java.io.EOFException::class.java) {
            ReferenceAssets.receive(context, name, bytes.copyOf(bytes.size - 1).inputStream())
        }
        val inbox = File(context.cacheDir, "reference-inbox")
        check(inbox.mkdirs() || inbox.isDirectory)
        val transfer = File(inbox, name.replace('/', '@') + ".mma")
        transfer.writeBytes(bytes)
        ReferenceAssets.importDebugInbox(context)
        assertFalse(transfer.exists())
        assertArrayEquals(original, active())
        assertThrows(IllegalArgumentException::class.java) {
            ReferenceAssets.receive(context, name, bytes.inputStream())
        }
        val file = File(context.noBackupFilesDir, "reference-assets/$version/$name/${item.version}")
        assertFalse(file.readBytes().contentEquals(bytes))
    }
}
