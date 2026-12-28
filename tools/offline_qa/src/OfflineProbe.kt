package ir.metromax.online

import android.app.Instrumentation
import android.os.Bundle
import ir.metromax.BuildConfig
import ir.metromax.data.reference.OfflineSet
import ir.metromax.data.reference.ReferenceDatabase
import ir.metromax.data.reference.ReferenceImport
import java.io.DataInputStream
import java.io.File
import java.net.Socket
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*

/** Exercises the minified Release code in a dedicated emulator package with no production login. */
class OfflineProbe : Instrumentation() {
    private lateinit var phase: String

    override fun onCreate(arguments: Bundle) {
        phase = requireNotNull(arguments.getString("phase"))
        start()
    }

    /** The host forwards only signed fixtures through adb reverse on loopback. */
    private fun request(name: String, offset: Int): JsonObject =
        Socket("127.0.0.1", PORT).use { socket ->
            socket.soTimeout = TIMEOUT_MS
            socket.getOutputStream().write(("$name $offset\n").toByteArray())
            val input = DataInputStream(socket.getInputStream())
            val data = ByteArray(input.readInt().also { require(it in 1..OfflineSet.MAX_FILE) })
            input.readFully(data)
            Json.parseToJsonElement(data.decodeToString()).jsonObject
        }

    override fun onStart() {
        val result = Bundle()
        try {
            check(!BuildConfig.DEBUG && targetContext.packageName.endsWith(".offlineqa"))
            runBlocking { exercise() }
            result.putString("probe", "PASS-$phase")
        } catch (failure: Exception) {
            result.putString("probe", failure.javaClass.simpleName + "-" + failure.stackTrace.firstOrNull())
        }
        finish(0, result)
    }

    /** A cold invocation must operate without the host. A damaged receipt must not bless a second bad file. */
    private suspend fun exercise() {
        val app = targetContext
        if (phase == "cold") {
            check(ReferenceDatabase.available(app))
            val db = ReferenceDatabase.open(app)
            try {
                check(db.dao().stations().isNotEmpty())
            } finally {
                db.close()
            }
            OfflineSet.names.forEach { OfflineSet.open(app, it).use { stream -> check(stream.read() >= 0) } }
            return
        }
        val (version, data) = ReferenceUpdates.verifiedBundle(request("network", 0), 0, BuildConfig.VERSION_CODE)
        var calls = 0
        suspend fun deliver(stop: Boolean) = OfflineDelivery.fetch(app, "", version) { args ->
            val name = args.getValue("p_name").jsonPrimitive.content
            val offset = args.getValue("p_offset").jsonPrimitive.int
            calls++
            if (stop && calls == STOP_AT) ServerResult.Offline
            else ServerResult.Ok(request(name, offset))
        }
        if (phase == "first") {
            check(!ReferenceDatabase.available(app))
            check(deliver(true) != null && !ReferenceDatabase.available(app))
            check(deliver(false) == null)
            ReferenceImport.install(app, version, data)
            check(ReferenceDatabase.available(app))
            val folder = File(app.noBackupFilesDir, "offline-set/$version")
            val names = OfflineSet.names.take(2)
            for (name in names) File(folder, name).writeBytes(byteArrayOf(1))
            for (name in names) check(!OfflineSet.present(app, version, name))
            val first = android.util.Base64.decode(request(names.first(), 0).getValue("data").jsonPrimitive.content, 0)
            val bad = first.clone().also { it[it.lastIndex] = (it.last() + 1).toByte() }
            check(runCatching { OfflineSet.save(app, version, names.first(), bad) }.isFailure)
            OfflineSet.save(app, version, names.first(), first)
            check(!OfflineSet.complete(app, version))
            check(!OfflineSet.present(app, version, names.last()))
            check(deliver(false) == null)
            OfflineSet.retain(app, version + 1)
            OfflineSet.open(app, names.first()).close()
        } else error("Unknown phase")
    }

    companion object {
        private const val PORT = 18762
        private const val TIMEOUT_MS = 30000
        private const val STOP_AT = 3
    }
}
