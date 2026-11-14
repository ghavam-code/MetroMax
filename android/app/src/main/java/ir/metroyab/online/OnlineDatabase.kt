package ir.metroyab.online

import ir.metroyab.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * The online database (Supabase, PostgREST API) with the publishable key: it may read the public metro tables and
 * add rows where a table's row level security allows it, nothing else. Table and column names: tools/publish/schema_map.py.
 */
object OnlineDatabase {
    val configured: Boolean get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_KEY.isNotBlank()

    /** Adds one row to [table]; [writeBody] writes its JSON. True when the server took it. */
    suspend fun insert(table: String, writeBody: (java.io.OutputStream) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val c = open("rest/v1/$table", "POST")
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Prefer", "return=minimal")
        c.doOutput = true
        c.setChunkedStreamingMode(64 * 1024)
        try {
            c.outputStream.buffered().use(writeBody)
            c.responseCode in 200..299
        } finally {
            c.disconnect()
        }
    }

    /** Reads rows of a public table ([query] is PostgREST's, e.g. "select=*&order=station_id"). */
    suspend fun <T> select(table: String, query: String, read: (InputStream) -> T): T? = withContext(Dispatchers.IO) {
        val c = open("rest/v1/$table?$query", "GET")
        try {
            if (c.responseCode in 200..299) c.inputStream.use(read) else null
        } finally {
            c.disconnect()
        }
    }

    private fun open(path: String, method: String): HttpURLConnection =
        (URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/" + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
            setRequestProperty("Accept", "application/json")
        }
}
