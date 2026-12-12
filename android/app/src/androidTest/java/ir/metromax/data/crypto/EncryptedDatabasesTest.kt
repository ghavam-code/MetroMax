package ir.metromax.data.crypto

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import android.database.sqlite.SQLiteDatabase as PlainDatabase

/** A database written before encryption is converted with every row and its version, and the plain copy is gone. */
@RunWith(AndroidJUnit4::class)
class EncryptedDatabasesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun a_plain_database_becomes_encrypted_with_its_rows_and_version() {
        val file =
            context.getDatabasePath("crypto-test.db").apply { parentFile?.mkdirs(); delete() }
        PlainDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE ride (id TEXT PRIMARY KEY, stations INTEGER)")
            repeat(500) { db.execSQL("INSERT INTO ride VALUES ('r$it', $it)") }
            db.version = 7
        }
        assertTrue(EncryptedDatabases.isPlain(file))
        val key = EncryptedDatabases.passphrase(context)

        assertTrue(EncryptedDatabases.convert(file, key))

        assertFalse(EncryptedDatabases.isPlain(file))
        assertFalse(java.io.File(file.path + ".plain-old").exists())
        SQLiteDatabase.openDatabase(file.path, key, null, SQLiteDatabase.OPEN_READONLY, null, null)
            .use { db ->
                assertEquals(7, db.version)
                db.rawQuery("SELECT COUNT(*), SUM(stations) FROM ride", null).use { c ->
                    c.moveToFirst()
                    assertEquals(500, c.getInt(0))
                    assertEquals((0 until 500).sum(), c.getInt(1))
                }
            }
        // The same key is given again: the passphrase is made once.
        assertEquals(key, EncryptedDatabases.passphrase(context))
        file.delete()
    }

    @Test
    fun a_file_that_is_not_a_database_is_left_alone() {
        val file = context.getDatabasePath("crypto-junk.db")
            .apply { parentFile?.mkdirs(); writeText("SQLite format 3\u0000 but not really") }
        assertFalse(EncryptedDatabases.convert(file, EncryptedDatabases.passphrase(context)))
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            EncryptedDatabases.keyFor(
                context,
                file
            )
        }
        assertTrue(file.exists() && file.readText().startsWith("SQLite format 3"))
        file.delete()
    }

    @Test
    fun a_database_with_the_derived_key_is_rekeyed_to_the_raw_key_and_keeps_its_rows() {
        val file =
            context.getDatabasePath("crypto-rekey.db").apply { parentFile?.mkdirs(); delete() }
        val pass = EncryptedDatabases.passphrase(context)
        System.loadLibrary("sqlcipher")
        SQLiteDatabase.openOrCreateDatabase(file, pass, null, null).use { db ->
            db.execSQL("CREATE TABLE ride (id TEXT PRIMARY KEY, stations INTEGER)")
            repeat(300) { db.execSQL("INSERT INTO ride VALUES ('r$it', $it)") }
            db.version = 3
        }
        assertTrue(EncryptedDatabases.toRawKey(file, pass))
        // Twice is harmless (an interrupted first run).
        assertTrue(EncryptedDatabases.toRawKey(file, pass))
        val began = System.nanoTime()
        SQLiteDatabase.openDatabase(
            file.path,
            EncryptedDatabases.rawKey(pass),
            null,
            SQLiteDatabase.OPEN_READONLY,
            null,
            null
        ).use { db ->
            assertEquals(3, db.version)
            db.rawQuery("SELECT COUNT(*) FROM ride", null)
                .use { c -> c.moveToFirst(); assertEquals(300, c.getInt(0)) }
        }
        android.util.Log.i(
            "MetroTiming",
            "raw-key open in ${(System.nanoTime() - began) / 1_000_000} ms"
        )
        file.delete()
    }

    /** As Room leaves it when the app is replaced: WAL mode, the newest rows only in the -wal file (the 1.1.94 bug). */
    @Test
    fun rows_still_in_the_wal_file_survive_the_rekey() {
        val live =
            context.getDatabasePath("crypto-wal-live.db").apply { parentFile?.mkdirs(); delete() }
        val copy = context.getDatabasePath("crypto-wal.db").apply { delete() }
        for (s in listOf("-wal", "-shm")) {
            java.io.File(live.path + s).delete(); java.io.File(copy.path + s).delete()
        }
        val pass = EncryptedDatabases.passphrase(context)
        System.loadLibrary("sqlcipher")
        val db = SQLiteDatabase.openDatabase(
            live.path,
            pass,
            null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING,
            null,
            null
        )
        db.rawQuery("PRAGMA wal_autocheckpoint=0", null).use { it.moveToFirst() }
        db.execSQL("CREATE TABLE trip (name TEXT)")
        db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        repeat(20) { db.execSQL("INSERT INTO trip VALUES ('t$it')") }
        // A killed app: the files as they are on disk now, the rows only in the -wal file.
        live.copyTo(copy, overwrite = true)
        java.io.File(live.path + "-wal").copyTo(java.io.File(copy.path + "-wal"), overwrite = true)
        db.close()
        assertTrue(java.io.File(copy.path + "-wal").length() > 0)

        assertTrue(EncryptedDatabases.toRawKey(copy, pass))
        SQLiteDatabase.openDatabase(
            copy.path,
            EncryptedDatabases.rawKey(pass),
            null,
            SQLiteDatabase.OPEN_READONLY,
            null,
            null
        ).use { r ->
            r.rawQuery("SELECT COUNT(*) FROM trip", null)
                .use { c -> c.moveToFirst(); assertEquals(20, c.getInt(0)) }
        }
        live.delete(); copy.delete()
    }
}
