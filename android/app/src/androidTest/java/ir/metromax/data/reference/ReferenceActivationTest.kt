package ir.metromax.data.reference

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.data.crypto.EncryptedDatabases
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.GZIPOutputStream

/** Exercises first installation, reopening offline, and preservation of the active file after a bad update. */
class ReferenceActivationTest {
    @Test
    fun signedRowsAreImportedOnlyIntoEncryptedStorage() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val prefix = UUID.randomUUID().toString()
        val ctx = object : ContextWrapper(target) {
            override fun getApplicationContext(): Context = this
            override fun getDatabasePath(name: String) = target.getDatabasePath(prefix + name)
            override fun deleteDatabase(name: String) = target.deleteDatabase(prefix + name)
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                target.getSharedPreferences(prefix + name, mode)
        }
        try {
            val template = ReferenceDatabase.encryptedRoom(ctx, "template")
            val snapshot = JSONObject()
            try {
                val db = template.openHelper.writableDatabase
                db.query("SELECT name FROM sqlite_master WHERE type='table'").use { tables ->
                    while (tables.moveToNext()) {
                        val table = tables.getString(0)
                        if (table in setOf(
                                "room_master_table",
                                "android_metadata",
                                "sqlite_sequence"
                            )
                        ) continue
                        val columns = JSONArray()
                        db.query("PRAGMA table_info($table)")
                            .use { while (it.moveToNext()) columns.put(it.getString(1)) }
                        val rows = JSONArray()
                        if (table == "meta") rows.put(JSONArray().put("data_version").put("123"))
                        snapshot.put(table, JSONObject().put("columns", columns).put("rows", rows))
                    }
                }
            } finally {
                template.close()
            }
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(snapshot.toString().toByteArray()) }
            ReferenceImport.install(ctx, 123, out.toByteArray())
            assertEquals(123L, ReferenceDatabase.installedVersion(ctx))
            val reopened = ReferenceDatabase.open(ctx)
            try {
                val db = reopened.openHelper.readableDatabase
                assertFalse(EncryptedDatabases.isPlain(java.io.File(db.path!!)))
                db.query("SELECT value FROM meta WHERE key='data_version'")
                    .use { assertTrue(it.moveToFirst()); assertEquals("123", it.getString(0)) }
            } finally {
                reopened.close()
            }
            assertThrows(IllegalStateException::class.java) {
                ReferenceImport.install(
                    ctx,
                    124,
                    out.toByteArray()
                )
            }
            assertEquals(123L, ReferenceDatabase.installedVersion(ctx))
        } finally {
            target.databaseList().filter { it.startsWith(prefix) }.forEach(target::deleteDatabase)
            for (name in listOf(
                "reference_db",
                "db_key"
            )) target.deleteSharedPreferences(prefix + name)
        }
    }
}
