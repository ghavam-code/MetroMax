package ir.metromax.data.reference

import android.content.Context
import ir.metromax.data.crypto.EncryptedDatabases
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.json.*
import net.zetetic.database.sqlcipher.SQLiteDatabase

/** Immutable supplement database per network generation. Only OfflineSet may publish or retire it. */
internal object StructuredAssets {
    private const val SCHEMA = 1
    private const val GUIDE = "guide/attractions.json"
    private const val STORIES = "guide/stories.json"
    private val csv = mapOf(
        "database/brt_platforms.csv" to ("platforms" to "platform_id,logical_id"),
        "database/brt_transfers.csv" to ("transfers" to "metro_id,platform_id,line_id,direction,walk_m,walk_s,enter,exit,valid,note"),
        "database/brt_legacy_ids.csv" to ("legacy" to "old_id,old_name,new_id,status,candidates"),
        "station_search_aliases.csv" to ("aliases" to "id,alias,note")
    )
    val names = csv.keys + setOf(GUIDE, STORIES)

    fun path(dir: File) = File(dir, "reference-v2-assets-${dir.name}.db")

    private fun open(context: Context, dir: File, write: Boolean): SQLiteDatabase {
        val file = path(dir)
        val key = if (write) EncryptedDatabases.supplementImportKey(context, file)
            else EncryptedDatabases.keyFor(context, file)
        return SQLiteDatabase.openDatabase(
            if (write) file.path + ".new" else file.path, key, null,
            if (write) SQLiteDatabase.CREATE_IF_NECESSARY else SQLiteDatabase.OPEN_READONLY,
            net.zetetic.database.DatabaseErrorHandler { _, error -> throw error }, null
        )
    }

    /** Build off to the side. The signed staging files survive interruption until publication is verified. */
    fun install(context: Context, dir: File, payload: (String) -> ByteArray) {
        val file = path(dir)
        val temp = File(file.path + ".new")
        Files.deleteIfExists(temp.toPath())
        open(context, dir, true).use { db ->
            db.execSQL("PRAGMA foreign_keys=ON")
            db.beginTransaction()
            try {
                db.execSQL("PRAGMA user_version=$SCHEMA")
                db.execSQL("CREATE TABLE guide(section TEXT, position INTEGER, station INTEGER, item TEXT NOT NULL, PRIMARY KEY(section,position))")
                db.execSQL("CREATE INDEX station_items ON guide(station,section)")
                db.execSQL("CREATE TABLE metadata(asset TEXT PRIMARY KEY, fields TEXT NOT NULL)")
                for ((name, spec) in csv) {
                    val (table, header) = spec
                    val fields = header.split(',')
                    val constraints = when (table) {
                        "platforms" -> ", UNIQUE(platform_id)"
                        "transfers" -> ", UNIQUE(metro_id,platform_id,line_id,direction), FOREIGN KEY(platform_id) REFERENCES platforms(platform_id)"
                        else -> ""
                    }
                    db.execSQL("CREATE TABLE $table(position INTEGER PRIMARY KEY, " +
                        fields.joinToString { "$it TEXT NOT NULL" } + constraints + ")")
                    val rows = payload(name).decodeToString().removePrefix("\uFEFF").lineSequence().iterator()
                    require(rows.next() == header)
                    val sql = "INSERT INTO $table($header) VALUES(" + fields.joinToString { "?" } + ")"
                    for (line in rows) {
                        if (line.isBlank()) continue
                        val values = line.split(',', limit = fields.size)
                        require(values.size == fields.size)
                        db.execSQL(sql, values.toTypedArray())
                    }
                }
                db.execSQL("CREATE INDEX metro_transfers ON transfers(platform_id,metro_id)")
                db.execSQL("CREATE INDEX station_groups ON platforms(logical_id)")
                for (name in listOf(GUIDE, STORIES)) {
                    val doc = Json.parseToJsonElement(payload(name).decodeToString()).jsonObject
                    val fields = doc.filterValues { it !is JsonArray }.toMutableMap()
                    fields.remove("brtLogical")?.jsonObject?.let { mapping ->
                        require(mapping == logical(db))
                    }
                    db.execSQL("INSERT INTO metadata VALUES(?,?)", arrayOf(name, JsonObject(fields).toString()))
                    for ((section, items) in doc) if (items is JsonArray) {
                        require(section in sections(name))
                        items.forEachIndexed { index, item ->
                            val station = item.jsonObject.getValue("s").jsonPrimitive.int
                            db.execSQL("INSERT INTO guide VALUES(?,?,?,?)", arrayOf<Any>(section, index, station, item.toString()))
                        }
                    }
                }
                db.rawQuery("PRAGMA quick_check", null).use { check(it.moveToFirst() && it.getString(0) == "ok") }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun sections(name: String) = if (name == GUIDE) listOf("places", "facilities") else listOf("stories")

    private fun logical(db: SQLiteDatabase) = buildJsonObject {
        db.rawQuery("SELECT platform_id,logical_id FROM platforms", null).use { c ->
            while (c.moveToNext()) put(c.getString(0), c.getInt(1))
        }
    }

    /** Retain the reader contract while reconstructing just the requested collection in memory. */
    fun read(context: Context, dir: File, name: String, station: Int? = null): ByteArray = open(context, dir, false).use { db ->
        require(name in names && db.version == SCHEMA)
        csv[name]?.let { (table, header) ->
            return@use buildString {
                appendLine(header)
                db.rawQuery("SELECT $header FROM $table ORDER BY position", null).use { c ->
                    while (c.moveToNext()) appendLine((0 until c.columnCount).joinToString(",") { c.getString(it) })
                }
            }.encodeToByteArray()
        }
        val fields = db.rawQuery("SELECT fields FROM metadata WHERE asset=?", arrayOf(name)).use {
            check(it.moveToFirst())
            Json.parseToJsonElement(it.getString(0)).jsonObject.toMutableMap()
        }
        val groups = if (name == GUIDE) logical(db) else null
        if (groups != null) fields["brtLogical"] = groups
        val stop = station?.let { groups?.get(it.toString())?.jsonPrimitive?.int ?: it }
        for (section in sections(name)) {
            fields[section] = buildJsonArray {
                val filter = if (stop == null) "" else " AND station=?"
                val args = if (stop == null) arrayOf(section) else arrayOf(section, stop.toString())
                db.rawQuery("SELECT item FROM guide WHERE section=?$filter ORDER BY position", args).use { c ->
                    while (c.moveToNext()) add(Json.parseToJsonElement(c.getString(0)))
                }
            }
        }
        JsonObject(fields).toString().encodeToByteArray()
    }
}
