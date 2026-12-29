package ir.metromax.data.reference

import android.content.Context
import ir.metromax.data.crypto.EncryptedDatabases
import kotlinx.serialization.json.*
import java.util.UUID
import java.util.zip.GZIPInputStream

/** Imports a signed snapshot into a separate encrypted database before making it available to readers. */
internal object ReferenceImport {
    private const val MAX_BYTES = 16 * 1024 * 1024
    private val tables = setOf(
        "line", "station", "route", "route_stop", "cell_station", "neighbor_station", "meta",
        "track_bend", "tt_pattern", "tt_pattern_stop", "tt_trip", "line_time", "geo_track"
    )

    fun install(context: Context, version: Long, compressed: ByteArray) {
        val text = GZIPInputStream(compressed.inputStream()).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                check(out.size() + count <= MAX_BYTES)
                out.write(buffer, 0, count)
            }
            out.toString("UTF-8")
        }
        val snapshot = Json.parseToJsonElement(text).jsonObject
        require(snapshot.keys == tables)
        val name = EncryptedDatabases.REFERENCE_PREFIX + UUID.randomUUID() + ".db"
        var active = false
        try {
            val room = ReferenceDatabase.encryptedRoom(context, name)
            try {
                val db = room.openHelper.writableDatabase
                db.beginTransaction()
                try {
                    for (table in tables) {
                        val payload = snapshot.getValue(table).jsonObject
                        val columns =
                            payload.getValue("columns").jsonArray.map { it.jsonPrimitive.content }
                        val expected = db.query("PRAGMA table_info($table)").use { cursor ->
                            buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
                        }
                        require(columns.size == expected.size && columns.toSet() == expected)
                        val fields = columns.joinToString(",") { "`$it`" }
                        val params = columns.joinToString(",") { "?" }
                        db.compileStatement("INSERT INTO $table ($fields) VALUES ($params)")
                            .use { insert ->
                                for (row in payload.getValue("rows").jsonArray) {
                                    require(row.jsonArray.size == columns.size)
                                    row.jsonArray.forEachIndexed { index, value ->
                                        if (value is JsonNull) insert.bindNull(index + 1)
                                        else insert.bindString(
                                            index + 1,
                                            value.jsonPrimitive.content
                                        )
                                    }
                                    insert.executeInsert()
                                }
                            }
                    }
                    db.query("SELECT value FROM meta WHERE key='data_version'").use {
                        check(it.moveToFirst() && it.getLong(0) == version)
                    }
                    db.query("PRAGMA integrity_check")
                        .use { check(it.moveToFirst() && it.getString(0) == "ok") }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            } finally {
                room.close()
            }
            ReferenceDatabase.activate(context, name, version)
            active = true
        } finally {
            if (!active) EncryptedDatabases.discardReference(context, name)
        }
    }
}
