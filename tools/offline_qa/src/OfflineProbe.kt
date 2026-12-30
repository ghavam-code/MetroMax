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
        if (phase == "lostKey") {
            check(app.packageName == "ir.metromax.offlineqa")
            verifyReader(B)
            val keys = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val alias = "metromax-secrets"
            check(keys.containsAlias(alias))
            keys.deleteEntry(alias)
            check(!keys.containsAlias(alias))
            return
        }
        if (phase in setOf("damage", "truncate", "schema", "interior")) {
            val prefs = app.getSharedPreferences("reference_db", 0)
            val name = checkNotNull(prefs.getString(if (phase == "truncate") "previous_filename" else "encrypted_filename", null))
            if (phase == "schema") {
                val room = ReferenceDatabase.encryptedRoom(app, name)
                try {
                    room.openHelper.writableDatabase.execSQL("PRAGMA user_version=999")
                } finally { room.close() }
            } else {
                java.io.RandomAccessFile(app.getDatabasePath(name), "rw").use { file ->
                    if (phase == "truncate") file.setLength(file.length() / 2)
                    else {
                        val offset = if (phase == "interior") file.length() / 2 else 64L
                        file.seek(offset)
                        val byte = file.read()
                        file.seek(offset)
                        file.write(byte xor 1)
                    }
                }
            }
            return
        }
        if (phase in setOf("coldA", "coldB", "rollback", "broken")) {
            if (phase == "broken") {
                check(!ReferenceDatabase.available(app))
                return
            }
            val expected = if (phase == "coldB") B else A
            verifyReader(expected)
            if (phase == "rollback") check(ReferenceDatabase.needsRepair(app))
            return
        }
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
        if (phase in setOf("precommit", "resume", "reinstall")) {
            check(version == B)
            if (phase == "reinstall") check(!ReferenceDatabase.available(app)) else verifyReader(A)
            check(deliver(false) == null)
            if (phase == "precommit") check(File(app.filesDir, "qa-interrupt").createNewFile())
            ReferenceImport.install(app, B, data)
            check(phase != "precommit")
            return
        }
        if (phase == "update") {
            check(version == B)
            verifyReader(A)
            if (ReferenceDatabase.installedVersion(app) == A) {
                check(deliver(true) != null)
                verifyReader(A)
                check(deliver(false) == null)
            } else {
                check(deliver(false) == null && calls == 0)
            }
            ReferenceImport.install(app, B, data)
            check(ReferenceDatabase.installedVersion(app) == B)
            val stale = File(app.noBackupFilesDir, "offline-set/999").also { it.mkdirs() }
            OfflineSet.retain(app, B)
            check(!stale.exists())
            verifyReader(A)
            return
        }
        if (phase == "downgrade") {
            verifyReader(B)
            check(version == A)
            check(runCatching { ReferenceImport.install(app, A, data) }.exceptionOrNull() is IllegalArgumentException)
            check(ReferenceDatabase.installedVersion(app) == B)
            verifyReader(B)
            return
        }
        if (phase == "first") {
            check(!ReferenceDatabase.available(app))
            check(deliver(true) != null && !ReferenceDatabase.available(app))
            check(deliver(false) == null)
            ReferenceImport.install(app, version, data)
            check(ReferenceDatabase.available(app))
            val folder = File(app.noBackupFilesDir, "offline-set/$version")
            val names = listOf("map/tabriz_borders.bin", "map/isfahan_borders.bin")
            check(names.all { it in OfflineSet.names })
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

    /** Check SQLCipher and a distinct signed payload, including while a newer set is active. */
    private suspend fun verifyReader(expected: Long) {
        val app = targetContext
        check(ReferenceDatabase.available(app))
        val room = ReferenceDatabase.open(app)
        try {
            check(room.dao().stations().isNotEmpty())
            room.openHelper.readableDatabase.query("SELECT value FROM meta WHERE key='data_version'").use {
                check(it.moveToFirst() && it.getLong(0) == expected)
            }
        } finally { room.close() }
        OfflineSet.names.forEach { name ->
            OfflineSet.open(app, name).use { input ->
                if (name == "guide/stories.json") {
                    val title = org.json.JSONObject(input.readBytes().decodeToString()).getJSONObject("source").getString("title")
                    check(title == "QA-$expected")
                } else check(input.read() >= 0)
            }
        }
    }

    companion object {
        private const val A = 1001L
        private const val B = 1002L
        private const val PORT = 18762
        private const val TIMEOUT_MS = 30000
        private const val STOP_AT = 3
    }
}
