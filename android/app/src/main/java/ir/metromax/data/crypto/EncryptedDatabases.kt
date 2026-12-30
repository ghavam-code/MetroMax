package ir.metromax.data.crypto

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import ir.metromax.security.SecretBox
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom

/**
 * The person's databases on the phone are encrypted (SQLCipher; docs/DATABASE_DESIGN.md §2). The passphrase is 32
 * random bytes made once, kept sealed by the Keystore ([SecretBox]). The shipped metro data (metro.db) is not:
 * it is in the APK for anyone, and its key would sit on the same phone.
 *
 * A database written before encryption existed is converted the first time it is opened (on Room's own background
 * thread): exported into an encrypted copy, checked, then swapped in atomically. An unsuccessful migration blocks access and preserves the source for retry.
 *
 * The key is used raw ([rawKey], SQLCipher's x'…' form): the passphrase is already 32 random bytes, so SQLCipher's
 * key derivation (256 000 rounds on every connection) adds no safety, only seconds (Dec 2026: 5.7 s for the first open
 * on the owner's phone, delaying the first station). Files made with the derived key (1.1.90-1.1.92) are re-keyed
 * once ([toRawKey]); if that fails they keep opening with the derived key.
 */
object EncryptedDatabases {
    private const val TAG = "EncryptedDatabases"
    private const val PREFS = "db_key"
    private const val KEY = "passphrase"
    internal const val REFERENCE_PREFIX = "reference-v2-"

    /** A probe or migration must leave the owner's only copy available for recovery. */
    private val preserveSource =
        net.zetetic.database.DatabaseErrorHandler { _, error -> throw error }
    private val PLAIN_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    @Volatile
    private var loaded = false

    /** Encrypted storage for this Room database (the builder of [name] in the app's databases folder). */
    fun <T : RoomDatabase> RoomDatabase.Builder<T>.encrypted(context: Context): RoomDatabase.Builder<T> =
        openHelperFactory(Factory(context.applicationContext))

    /** True when [file] is an unencrypted SQLite database (its header can be read). */
    fun isPlain(file: File): Boolean = file.exists() && file.length() >= PLAIN_HEADER.size &&
            file.inputStream().use { input -> ByteArray(PLAIN_HEADER.size).also { input.read(it) } }
                .contentEquals(PLAIN_HEADER)

    /** Legacy and personal databases retain their original wrapped key. */
    internal fun passphrase(context: Context): String = passphrase(context, KEY)

    /** New reference files use independent random keys so a failed unwrap never replaces personal credentials. */
    @Synchronized
    private fun passphrase(context: Context, key: String): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(key, null)?.let { sealed ->
            return checkNotNull(SecretBox.open(sealed)) { "Stored database key is unavailable" }
        }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val made = bytes.joinToString("") { "%02x".format(it) }
        check(
            prefs.edit().putString(key, SecretBox.seal(made)).commit()
        ) { "Could not persist database key" }
        return made
    }

    /** The passphrase as SQLCipher's raw key: its 32 bytes are the key itself, no derivation. */
    fun rawKey(passphrase: String): String = "x'$passphrase'"

    private fun rawFlag(file: File) = "raw_" + file.name

    /** True when [file] opens with [key] (a wrong key fails at the first read). */
    private fun opensWith(file: File, key: String): Boolean = runCatching {
        SQLiteDatabase.openDatabase(
            file.path,
            key,
            null,
            SQLiteDatabase.OPEN_READONLY,
            preserveSource,
            null
        ).use { db ->
            db.rawQuery("SELECT count(*) FROM sqlite_master", null).use { it.moveToFirst() }
        }
    }.getOrDefault(false)

    /**
     * Re-keys an encrypted [file] made with the derived key to the raw key, checked by opening it again. True when it
     * opens with the raw key afterwards (also when an earlier run already did it); false leaves it on the derived key.
     */
    fun toRawKey(file: File, passphrase: String): Boolean {
        loadLibrary()
        val raw = rawKey(passphrase)
        if (opensWith(file, raw)) return true
        return runCatching {
            val db = SQLiteDatabase.openDatabase(
                file.path,
                passphrase,
                null,
                SQLiteDatabase.OPEN_READWRITE,
                preserveSource,
                null
            )
            try {
                // Room keeps the file in WAL mode, the latest writes still in the -wal file (encrypted with the old key):
                // they must be in the main file before it is re-keyed, or they would be lost. disableWriteAheadLogging()
                // does nothing on a connection opened without WAL, so the journal mode is changed (and checked) here.
                db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
                val mode = db.rawQuery("PRAGMA journal_mode=DELETE", null)
                    .use { if (it.moveToFirst()) it.getString(0) else null }
                check(mode.equals("delete", ignoreCase = true)) { "journal mode still $mode" }
                db.changePassword(raw)
            } finally {
                db.close()
            }
            check(opensWith(file, raw)) { "does not open with the raw key" }
            for (suffix in listOf("-wal", "-shm")) File(file.path + suffix).delete()
            Log.i(TAG, "${file.name} re-keyed")
            true
        }.getOrElse { e ->
            Log.e(TAG, "could not re-key ${file.name}; it keeps its derived key", e)
            false
        }
    }

    /** The key [file] opens with, converting or re-keying it first when that is still to be done. */
    @Synchronized
    internal fun keyFor(context: Context, file: File): String {
        loadLibrary()
        if (file.name.startsWith(REFERENCE_PREFIX)) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            check(!file.exists() || prefs.contains(file.name)) { "Reference key unavailable" }
            return rawKey(passphrase(context, file.name))
        }
        val passphrase = passphrase(context)
        val raw = rawKey(passphrase)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val flag = rawFlag(file)
        val previous = File(file.path + ".plain-old")
        if (previous.exists()) {
            if (!file.exists()) Files.move(
                previous.toPath(),
                file.toPath(),
                StandardCopyOption.ATOMIC_MOVE
            )
            else {
                check(
                    opensWith(file, raw) || opensWith(
                        file,
                        passphrase
                    )
                ) { "Cannot verify previous migration" }
                Files.delete(previous.toPath())
            }
        }
        if (prefs.getBoolean(flag, false) && !isPlain(file)) return raw
        val ok = when {
            !file.exists() -> true                      // a new database: raw from the start
            isPlain(file) -> {
                check(convert(file, raw)) { "Encrypted migration incomplete for ${file.name}" }
                true
            }

            else -> toRawKey(file, passphrase)
        }
        if (!ok) return passphrase
        prefs.edit().putBoolean(flag, true).commit()
        return raw
    }

    /** A redownload can replace a lost supplement key. Temporary failures must leave it untouched. */
    @Synchronized
    internal fun supplementImportKey(context: Context, file: File): String {
        require(file.name.startsWith("reference-v2-assets-"))
        loadLibrary()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(file.name, null)
        if (stored != null) {
            val opened = SecretBox.openStatus(stored)
            when (opened.status) {
                SecretBox.Status.READY -> return rawKey(checkNotNull(opened.plain))
                SecretBox.Status.TEMPORARY -> error("Supplement key temporarily unavailable")
                SecretBox.Status.LOST -> check(prefs.edit().remove(file.name).commit())
            }
        }
        return rawKey(passphrase(context, file.name))
    }

    /** Retire the per-generation key only after its no-backup directory was removed. */
    @Synchronized
    internal fun forgetSupplement(context: Context, file: File) {
        require(file.name.startsWith("reference-v2-assets-") && !file.exists())
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(file.name).apply()
    }

    /** Retire the matching wrapped key only after the reference file was removed. */
    @Synchronized
    internal fun discardReference(context: Context, name: String) {
        require(name.startsWith("reference-") && name.endsWith(".db"))
        val file = context.getDatabasePath(name)
        if (context.deleteDatabase(name) || !file.exists()) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(rawFlag(file)).remove(name).apply()
        } else Log.w(TAG, "Old reference could not be retired")
    }

    private fun loadLibrary() {
        if (!loaded) synchronized(this) {
            if (!loaded) {
                System.loadLibrary("sqlcipher"); loaded = true
            }
        }
    }

    /**
     * Copies the plain database [file] into an encrypted one with [passphrase] (the raw key, see [rawKey]) and swaps them. True when the file is
     * encrypted afterwards; false (plain file untouched) on any failure.
     */
    fun convert(file: File, passphrase: String): Boolean {
        loadLibrary()
        val copy = File(file.path + ".encrypting")
        return runCatching {
            copy.delete()
            // The connection may not create files: the attached copy starts as an empty file (a new database to SQLite).
            check(copy.createNewFile()) { "could not make the copy" }
            val plain = SQLiteDatabase.openDatabase(
                file.path,
                "",
                null,
                SQLiteDatabase.OPEN_READWRITE,
                preserveSource,
                null
            )
            val version: Int
            try {
                // One connection only: what is attached must be seen by every statement that follows.
                plain.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)
                    .use { check(it.moveToFirst() && it.getInt(0) == 0) }
                plain.rawQuery("PRAGMA journal_mode=DELETE", null).use {
                    check(it.moveToFirst() && it.getString(0).equals("delete", ignoreCase = true))
                }
                version = plain.version
                plain.execSQL(
                    "ATTACH DATABASE ? AS encrypted KEY ?",
                    arrayOf<Any>(copy.path, passphrase)
                )
                // A SELECT runs only when it is stepped.
                plain.rawQuery("SELECT sqlcipher_export('encrypted')", null)
                    .use { it.moveToFirst() }
                plain.execSQL("DETACH DATABASE encrypted")
            } finally {
                plain.close()
            }
            // The copy must open with the key; it gets Room's version, then must read it back, before the plain file goes.
            val check = SQLiteDatabase.openDatabase(
                copy.path,
                passphrase,
                null,
                SQLiteDatabase.OPEN_READWRITE,
                null,
                null
            )
            try {
                check.rawQuery("PRAGMA integrity_check", null).use {
                    check(it.moveToFirst() && it.getString(0) == "ok" && !it.moveToNext())
                }
                check.version = version
                check(check.version == version) { "version ${check.version} != $version" }
            } finally {
                check.close()
            }
            Files.move(
                copy.toPath(),
                file.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
            Log.i(TAG, "${file.name} is encrypted now")
            true
        }.getOrElse { e ->
            Log.e(
                TAG,
                "could not encrypt ${file.name}; it stays as it was (copy ${copy.exists()} ${copy.length()})",
                e
            )
            copy.delete()
            false
        }
    }

    /** Converts a plain file on first open, then opens it encrypted; conversion failure prevents opening the database. */
    private class Factory(private val context: Context) : SupportSQLiteOpenHelper.Factory {
        override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
            Helper(context, configuration)
    }

    private class Helper(
        private val context: Context,
        private val configuration: SupportSQLiteOpenHelper.Configuration
    ) : SupportSQLiteOpenHelper {
        /** Room sets this while the database is built (often on the main thread): kept until the first real use. */
        @Volatile
        private var wal: Boolean? = null

        // Made on the first query, on Room's own threads: the conversion never runs on the main thread.
        private val made = lazy {
            val file = context.getDatabasePath(
                configuration.name ?: error("an in-memory database is not encrypted")
            )
            loadLibrary()
            val key = keyFor(context, file)
            val helper =
                SupportOpenHelperFactory(key.toByteArray(Charsets.US_ASCII)).create(configuration)
            wal?.let(helper::setWriteAheadLoggingEnabled)
            helper
        }
        @Volatile
        private var timed = false
        private val delegate: SupportSQLiteOpenHelper by made

        override val databaseName: String? get() = configuration.name
        override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
            wal = enabled
            if (made.isInitialized()) delegate.setWriteAheadLoggingEnabled(enabled)
        }

        override val writableDatabase: SupportSQLiteDatabase
            get() {
                if (timed) return delegate.writableDatabase
                // The first open pays the conversion and the key's cost: measured on the phone (adb logcat -s MetroTiming).
                val began = SystemClock.elapsedRealtime()
                return delegate.writableDatabase.also {
                    timed = true
                    Log.i(
                        "MetroTiming",
                        "${configuration.name} opened in ${SystemClock.elapsedRealtime() - began} ms"
                    )
                }
            }
        override val readableDatabase: SupportSQLiteDatabase get() = delegate.readableDatabase
        override fun close() = delegate.close()
    }
}
