package ir.metromax.online

import ir.metromax.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * The online database (PostgREST) with the publishable key: tries [BuildConfig.ONLINE_PRIMARY_URL] first
 * (custom domain), then Supabase; when both fail the callers treat the phone as offline and keep using the
 * local reference for routing. Table names: tools/publish/schema_map.py.
 */
object OnlineDatabase {
    /** Account calls probe the gateway before submitting sensitive requests in either build. */
    internal val accountFunctions = setOf(
        "app_register", "login_password", "login_manage", "login_change", "app_entitlement", "login_flow", "login_flow_v4", "account_status"
    )
    private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
    private const val PROBE_MS = 2_000
    private const val PRIMARY_CONNECT_MS = 5_000
    private const val PRIMARY_READ_MS = 8_000
    private const val SECONDARY_CONNECT_MS = 20_000
    private const val SECONDARY_READ_MS = 60_000

    @Volatile private var connectivity: android.net.ConnectivityManager? = null
    private var network: android.net.Network? = null
    private var routes = newPicker()

    internal fun attach(context: android.content.Context) {
        connectivity = context.getSystemService(android.net.ConnectivityManager::class.java)
    }

    /** Old responses only affect their own network's picker after Wi-Fi or mobile handover. */
    private fun currentPicker(): OnlineHostPicker {
        val manager = connectivity
        val current = manager?.activeNetwork
        val picker = synchronized(this) {
            if (network != current) {
                network = current
                routes = newPicker()
            }
            routes
        }
        if (manager != null && current == null) throw java.io.IOException("No active network")
        return picker
    }

    private fun newPicker() = OnlineHostPicker(
        nowMs = android.os.SystemClock::elapsedRealtime,
        primary = BuildConfig.ONLINE_PRIMARY_URL,
        secondary = BuildConfig.SUPABASE_URL.ifBlank { BuildConfig.ACCOUNT_DB_URL },
    )

    val configured: Boolean
        get() = BuildConfig.SUPABASE_KEY.isNotBlank() &&
            (BuildConfig.ONLINE_PRIMARY_URL.isNotBlank() || BuildConfig.SUPABASE_URL.isNotBlank() ||
                BuildConfig.ACCOUNT_DB_URL.isNotBlank())

    /** A raw response preserves status and range so callers can handle authentication and paging. */
    data class HttpResult(val code: Int, val body: String, val contentRange: String?, val retryAfter: String? = null)

    /** Sends JSON on IO with the publishable key; credentials and responses are never logged or stored. */
    suspend fun request(
        method: String,
        path: String,
        token: String? = null,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): HttpResult = withContext(Dispatchers.IO) {
        require(
            configured || path.removePrefix("rest/v1/rpc/") in accountFunctions &&
                path.startsWith("rest/v1/rpc/")
        )
        exchange(path.trimStart('/'), method, token, headers) { c ->
            if (body != null) {
                c.setRequestProperty("Content-Type", "application/json")
                c.doOutput = true
                val bytes = body.toByteArray(Charsets.UTF_8)
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
            }
        }
    }

    /** Stream the protected recording and require a positive RPC acknowledgement before retiring it. */
    suspend fun uploadRecording(writeBody: (OutputStream) -> Unit): HttpResult =
        withContext(Dispatchers.IO) {
            val result = exchange("rest/v1/rpc/submit_recording", "POST", token = null, headers = emptyMap()) { c ->
                c.setRequestProperty("Content-Type", "application/json")
                c.doOutput = true
                c.setChunkedStreamingMode(64 * 1024)
                c.outputStream.buffered().use(writeBody)
            }
            result
        }

    /** Reads rows of a public table ([query] is PostgREST's, e.g. "select=*&order=station_id"). */
    suspend fun <T> select(table: String, query: String, read: (InputStream) -> T): T? =
        withContext(Dispatchers.IO) {
            val plan = currentPicker().plan("GET", table, ::gatewayHealthy)
            val hosts = plan.hosts
            if (hosts.isEmpty()) return@withContext null
            var lastError: Exception? = null
            for ((index, base) in hosts.withIndex()) {
                val c = open(base, "rest/v1/$table?$query", "GET")
                try {
                    val code = c.responseCode
                    if (code in 200..299) {
                        plan.result(base, true)
                        return@withContext c.inputStream.use(read)
                    }
                    if (!OnlineHostPicker.shouldFailover(code) || index == hosts.lastIndex) {
                        if (OnlineHostPicker.shouldFailover(code)) plan.result(base, false)
                        return@withContext null
                    }
                    plan.result(base, false)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    plan.result(base, false)
                    lastError = e
                    if (index == hosts.lastIndex) throw e
                } finally {
                    c.disconnect()
                }
            }
            lastError?.let { throw it }
            null
        }

    private fun exchange(
        path: String,
        method: String,
        token: String?,
        headers: Map<String, String>,
        write: (HttpURLConnection) -> Unit,
    ): HttpResult {
        val plan = currentPicker().plan(method, path, ::gatewayHealthy)
        val account = method == "POST" && path.removePrefix("rest/v1/rpc/") in accountFunctions
        return execute(plan, token, headers, account, { open(it, path, method) }, write)
    }

    /** Exercise the exact production request loop with local in-memory connections in JVM tests. */
    internal fun execute(
        plan: OnlineHostPicker.Plan, token: String?, headers: Map<String, String>, account: Boolean,
        connection: (String) -> HttpURLConnection, write: (HttpURLConnection) -> Unit
    ): HttpResult {
        val hosts = plan.hosts
        require(hosts.isNotEmpty()) { "no online host configured" }
        var last: HttpResult? = null
        var lastError: Exception? = null
        for ((index, base) in hosts.withIndex()) {
            val c = connection(base)
            try {
                if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
                headers.forEach { (name, value) -> c.setRequestProperty(name, value) }
                write(c)
                val code = c.responseCode
                if (account && BuildConfig.DEBUG) android.util.Log.d("AccountHttp", "POST status=$code")
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                val result = HttpResult(
                    code,
                    stream?.use { readBoundedResponseBody(it, MAX_RESPONSE_BYTES, code) }.orEmpty(),
                    c.getHeaderField("Content-Range"),
                    if (code == 429) c.getHeaderField("Retry-After") else null
                )
                if (!OnlineHostPicker.shouldFailover(code) || index == hosts.lastIndex) {
                    if (!OnlineHostPicker.shouldFailover(code)) plan.result(base, true)
                    else if (index == hosts.lastIndex) plan.result(base, false)
                    return result
                }
                plan.result(base, false)
                last = result
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                plan.result(base, false)
                lastError = e
                if (index == hosts.lastIndex) throw e
            } finally {
                c.disconnect()
            }
        }
        return last ?: throw (lastError ?: IllegalStateException("online exchange failed"))
    }

    /** No passenger token, request body or redirects on the preflight. */
    private fun gatewayHealthy(base: String): Boolean {
        val connection = open(base, "rest/v1/base_setting?limit=0", "HEAD")
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = PROBE_MS
            connection.readTimeout = PROBE_MS
            val code = connection.responseCode
            if (BuildConfig.DEBUG) android.util.Log.d("AccountHttp", "HEAD status=$code")
            OnlineHostPicker.probeReachable(code)
        } catch (error: java.io.IOException) {
            if (BuildConfig.DEBUG) android.util.Log.d("AccountHttp", "HEAD ${error.javaClass.simpleName}")
            false
        } finally {
            connection.disconnect()
        }
    }

    private fun open(base: String, path: String, method: String): HttpURLConnection {
        val primary = OnlineHostPicker.normalize(BuildConfig.ONLINE_PRIMARY_URL)
        val fast = primary != null && base == primary
        return (URL(base.trimEnd('/') + "/" + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            useCaches = false
            connectTimeout = if (fast) PRIMARY_CONNECT_MS else SECONDARY_CONNECT_MS
            // SMS and identity checks can take longer than the read-only failover window.
            instanceFollowRedirects = false
            val read = OnlineHostPicker.isRead(method) || OnlineHostPicker.isReferenceRead(method, path)
            readTimeout = if (fast && read) PRIMARY_READ_MS else SECONDARY_READ_MS
            setRequestProperty("apikey", BuildConfig.SUPABASE_KEY.ifBlank { BuildConfig.ACCOUNT_DB_KEY })
            setRequestProperty("Accept", "application/json")
        }
    }
}
