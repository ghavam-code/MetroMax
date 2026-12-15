package ir.metromax.online

import ir.metromax.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * The online database (Supabase, PostgREST API) with the publishable key: it may read the public metro tables and
 * add rows where a table's row level security allows it, nothing else. Table and column names: tools/publish/schema_map.py.
 */
object OnlineDatabase {
    /** Debug uses real passenger credentials but cannot submit test rides or other background data. */
    internal val accountFunctions = setOf("app_register", "login_password", "login_manage", "login_change", "app_entitlement", "login_flow")
    private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
    val configured: Boolean get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_KEY.isNotBlank()

    /** A raw response preserves status and range so callers can handle authentication and paging. */
    data class HttpResult(val code: Int, val body: String, val contentRange: String?)

    /** Sends JSON on IO with the publishable key; credentials and responses are never logged or stored. */
    suspend fun request(
        method: String,
        path: String,
        token: String? = null,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): HttpResult = withContext(Dispatchers.IO) {
        require(configured || path.removePrefix("rest/v1/rpc/") in accountFunctions && path.startsWith("rest/v1/rpc/"))
        val c = open(path.trimStart('/'), method, account = !configured)
        try {
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            headers.forEach { (name, value) -> c.setRequestProperty(name, value) }
            if (body != null) {
                c.setRequestProperty("Content-Type", "application/json")
                c.doOutput = true
                c.outputStream.writer(Charsets.UTF_8).use { it.write(body) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            HttpResult(
                code,
                stream?.use { readBoundedResponseBody(it, MAX_RESPONSE_BYTES, code) }.orEmpty(),
                c.getHeaderField("Content-Range")
            )
        } finally {
            c.disconnect()
        }
    }

    /** Adds one row to [table]; [writeBody] writes its JSON. True when the server took it. */
    suspend fun insert(table: String, writeBody: (OutputStream) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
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
    suspend fun <T> select(table: String, query: String, read: (InputStream) -> T): T? =
        withContext(Dispatchers.IO) {
            val c = open("rest/v1/$table?$query", "GET")
            try {
                if (c.responseCode in 200..299) c.inputStream.use(read) else null
            } finally {
                c.disconnect()
            }
        }

    private fun open(path: String, method: String, account: Boolean = false): HttpURLConnection =
        (URL((if (account) BuildConfig.ACCOUNT_DB_URL else BuildConfig.SUPABASE_URL).trimEnd('/') + "/" + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("apikey", if (account) BuildConfig.ACCOUNT_DB_KEY else BuildConfig.SUPABASE_KEY)
            setRequestProperty("Accept", "application/json")
        }
}
