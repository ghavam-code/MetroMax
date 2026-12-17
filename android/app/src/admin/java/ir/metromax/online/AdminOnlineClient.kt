package ir.metromax.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException

/** One exact page and its server-reported total; no estimate is substituted for missing counts. */
data class OnlinePage(val rows: List<Map<String, OnlineCell>>, val total: Long)

/** Uses Supabase Auth and the shared transport, keeping the session strictly in this instance's memory. */
class AdminOnlineClient(private val cellLabels: OnlineCellLabels) {
    private var generation = 0L
    @Volatile
    var session: AdminSession? = null
        private set

    /** Drops credentials immediately; the caller cancels any operation before signing out. */
    @Synchronized
    fun signOut() {
        generation++; session = null
    }

    /** Obtains a password-grant session; the overview RPC subsequently verifies administrator membership. */
    suspend fun signIn(email: String, password: String): OnlineResult<Unit> =
        authenticate("password", mapOf("email" to email, "password" to password), email)

    /** Rotates the refresh token and forgets the session when the server rejects it. */
    suspend fun refresh(): OnlineResult<Unit> {
        val previous = session ?: return OnlineResult.WrongCredentials
        val result = authenticate(
            "refresh_token",
            mapOf("refresh_token" to previous.refreshToken),
            previous.email
        )
        if (result is OnlineResult.Failure && result !is OnlineResult.NoNetwork) signOut()
        return result
    }

    /** Reads the protected overview; a denied RPC clears even an otherwise valid Auth session. */
    suspend fun overview(): OnlineResult<List<OnlineTable>> {
        val result = overview("admin_table_overview_v2")
        return if (result == OnlineResult.Server(HTTP_NOT_FOUND)) overview("admin_table_overview") else result
    }

    private suspend fun overview(rpc: String): OnlineResult<List<OnlineTable>> =
        read("POST", "rest/v1/rpc/$rpc", "{}") {
            OnlineDataProtocol.json.decodeFromString<List<OnlineTable>>(it.body).onEach { table ->
                OnlineDataProtocol.rowsPath(table, 0, OnlineDataProtocol.PAGE_SIZE)
                require(table.rowCount >= 0) { "Invalid count" }
            }
        }

    /** The odd rides waiting for a decision (administrators only). */
    suspend fun ridesInReview(): OnlineResult<List<RideInReview>> =
        read("POST", "rest/v1/rpc/rides_in_review", "{}") {
            RideInReview.parse(it.body) { start -> OnlineDataDisplay.cell(start, cellLabels) }
        }

    /** Approves (the ride earns its points now) or rejects (it stays, earning nothing) one waiting ride. */
    suspend fun decideRide(rideId: String, approve: Boolean): OnlineResult<Boolean> {
        val body = OnlineDataProtocol.json.encodeToString(JsonObject.serializer(), buildJsonObject {
            put("p_ride", rideId); put("p_approve", approve)
        })
        return read("POST", "rest/v1/rpc/ride_decide", body) {
            OnlineDataProtocol.json.parseToJsonElement(it.body).jsonObject["ok"]?.jsonPrimitive?.booleanOrNull == true
        }
    }

    /** Removes the uploaded recording with that file name (administrators only; the database allows no other delete). */
    suspend fun deleteUpload(fileName: String): OnlineResult<Unit> =
        read(
            "DELETE",
            OnlineDataProtocol.uploadPath(fileName),
            headers = mapOf("Prefer" to "return=minimal")
        ) { }

    /** Fetches comments and types independently of row data so empty relations remain inspectable. */
    suspend fun columns(table: String): OnlineResult<List<OnlineColumn>> =
        read("POST", "rest/v1/rpc/admin_table_columns", OnlineDataProtocol.columnsBody(table)) {
            OnlineDataProtocol.columns(it.body)
        }

    /** Reads one bounded page, requiring an exact count rather than inventing a total. */
    suspend fun rows(
        table: OnlineTable,
        offset: Long,
        limit: Int
    ): OnlineResult<OnlinePage> =
        read(
            "GET",
            OnlineDataProtocol.rowsPath(table, offset, limit),
            headers = mapOf("Prefer" to "count=exact")
        ) {
            OnlinePage(
                OnlineDataProtocol.json.decodeFromString<List<JsonObject>>(it.body).map { row ->
                    row.mapValues { cell -> OnlineDataDisplay.preview(cell.value, cellLabels) }
                },
                requireNotNull(OnlineDataProtocol.total(it.contentRange)) { "Invalid range" },
            )
        }

    /** Parses auth on IO and checks cancellation before publishing credentials after a blocking request. */
    private suspend fun authenticate(
        grant: String,
        body: Map<String, String>,
        email: String
    ): OnlineResult<Unit> = withContext(Dispatchers.IO) {
        val startedGeneration = synchronized(this@AdminOnlineClient) { generation }
        try {
            val response = OnlineDatabase.request(
                "POST",
                "auth/v1/token?grant_type=$grant",
                body = OnlineDataProtocol.json.encodeToString(body)
            )
            val failure = OnlineDataProtocol.failure(
                response.code,
                response.body,
                passwordGrant = grant == "password"
            )
            if (failure != null) return@withContext failure
            val parsed = try {
                OnlineDataProtocol.session(
                    response.body,
                    email,
                    System.currentTimeMillis() / MILLIS_PER_SECOND
                )
            } catch (_: RuntimeException) {
                return@withContext OnlineResult.Server(response.code)
            }
            val context = currentCoroutineContext()
            synchronized(this@AdminOnlineClient) {
                context.ensureActive()
                if (startedGeneration != generation) return@withContext OnlineResult.WrongCredentials
                session = parsed
            }
            OnlineResult.Success(Unit)
        } catch (error: ResponseTooLargeException) {
            OnlineResult.Server(error.code)
        } catch (_: IOException) {
            OnlineResult.NoNetwork
        }
    }

    /** Refreshes near expiry and retries exactly once after 401; parsing and HTTP never run on the UI thread. */
    private suspend fun <T> read(
        method: String,
        path: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        parse: (OnlineDatabase.HttpResult) -> T,
    ): OnlineResult<T> = withContext(Dispatchers.IO) {
        val current = session ?: return@withContext OnlineResult.WrongCredentials
        if (OnlineDataProtocol.needsRefresh(
                current,
                System.currentTimeMillis() / MILLIS_PER_SECOND
            )
        ) {
            val refreshed = refresh()
            if (refreshed is OnlineResult.Failure) return@withContext refreshed
        }
        try {
            var response = OnlineDatabase.request(method, path, session?.accessToken, body, headers)
            if (response.code == HTTP_UNAUTHORIZED) {
                val refreshed = refresh()
                if (refreshed is OnlineResult.Failure) {
                    signOut()
                    return@withContext refreshed
                }
                response = OnlineDatabase.request(method, path, session?.accessToken, body, headers)
            }
            val failure = OnlineDataProtocol.failure(response.code, response.body)
            if (failure != null) {
                if (failure == OnlineResult.WrongCredentials || failure == OnlineResult.NotAdministrator) signOut()
                return@withContext failure
            }
            try {
                OnlineResult.Success(parse(response))
            } catch (_: RuntimeException) {
                OnlineResult.Server(response.code)
            }
        } catch (error: ResponseTooLargeException) {
            OnlineResult.Server(error.code)
        } catch (_: IOException) {
            OnlineResult.NoNetwork
        }
    }

    companion object {
        private const val MILLIS_PER_SECOND = 1_000L
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_UNAUTHORIZED = 401
    }
}
