package ir.metromax.online

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder

/** A table supplied by the administrator RPC, including the server's stable ordering column. */
@Serializable
data class OnlineTable(
    @SerialName("table_name") val name: String,
    val description: String? = null,
    @SerialName("row_count") val rowCount: Long,
    @SerialName("sort_column") val sortColumn: String,
    @SerialName("only_administrators") val onlyAdministrators: Boolean,
    @SerialName("sort_columns") val sortColumns: List<String>? = null,
)

/** Database column metadata remains available even when the selected relation has no rows. */
@Serializable
data class OnlineColumn(
    @SerialName("column_name") val name: String,
    @SerialName("data_type") val dataType: String,
    val description: String? = null,
    @SerialName("ordinal_position") val ordinalPosition: Int,
)

/** Typed failures keep response bodies and secrets out of UI messages and logs. */
sealed interface OnlineResult<out T> {
    data class Success<T>(val value: T) : OnlineResult<T>

    sealed interface Failure : OnlineResult<Nothing>
    data object WrongCredentials : Failure
    data object NotAdministrator : Failure
    data object NoNetwork : Failure
    data class Server(val code: Int) : Failure
}

/** Pure protocol rules are shared by authentication and paging and are testable without Android. */
object OnlineDataProtocol {
    const val PAGE_SIZE = 100
    private const val REFRESH_MARGIN_SECONDS = 60L
    private const val SESSION_ABSENCE_LIMIT_MILLIS = 10 * 60 * 1_000L
    private const val SUCCESS_MIN = 200
    private const val SUCCESS_MAX = 299
    private const val BAD_REQUEST = 400
    private const val UNAUTHORIZED = 401
    private const val FORBIDDEN = 403
    private val identifier = Regex("[a-z0-9_]+")
    private val catalogName = Regex("[\\p{L}\\p{N}_][\\p{L}\\p{M}\\p{N}_ -]{0,62}")
    private val range = Regex("(?:(\\d+)-(\\d+)|\\*)/(\\d+)")
    val json = Json { ignoreUnknownKeys = true }

    /** Refreshes before expiry so a token cannot expire during a routine page request. */
    fun needsRefresh(session: AdminSession, nowSeconds: Long): Boolean =
        session.expiresAtSeconds - nowSeconds < REFRESH_MARGIN_SECONDS

    /** Expires a session on return after a long absence; a backwards clock also requires signing in again. */
    fun sessionIsStale(
        leftAtMillis: Long?,
        nowMillis: Long,
        limitMillis: Long = SESSION_ABSENCE_LIMIT_MILLIS
    ): Boolean {
        require(limitMillis > 0) { "Invalid session absence limit" }
        if (leftAtMillis == null) return false
        return nowMillis < leftAtMillis || nowMillis - leftAtMillis >= limitMillis
    }

    /** Uses the bounded upload view while retaining the base table's identity in the overview. */
    fun rowsTable(table: String): String {
        require(catalogName.matches(table) && !table.equals("administrators", true)) { "Invalid identifier" }
        return if (table == "phone_uploads") "phone_uploads_preview" else table
    }

    /** Validates RPC arguments before serializing them, including the upload preview view. */
    fun columnsBody(table: String): String {
        require(catalogName.matches(table) && !table.equals("administrators", true)) { "Invalid identifier" }
        return """{"target_table":"$table"}"""
    }

    /** Parses ordered metadata independently of rows so empty tables still expose their schema. */
    fun columns(body: String): List<OnlineColumn> =
        json.decodeFromString<List<OnlineColumn>>(body).onEach {
            require(it.name.isNotBlank() && it.dataType.isNotBlank() && it.ordinalPosition > 0) { "Invalid column" }
        }.sortedBy { it.ordinalPosition }

    /** Retains every base column and adds only the preview's computed columns with their own comments. */
    fun displayColumns(base: List<OnlineColumn>, preview: List<OnlineColumn>): List<OnlineColumn> =
        base + preview.filter { column -> base.none { it.name == column.name } }

    /** Uses division without overflow and keeps an empty table on its single empty page. */
    fun pageCount(total: Long): Long {
        require(total >= 0) { "Invalid count" }
        return if (total == 0L) 1L else (total - 1) / PAGE_SIZE + 1
    }

    /** The only name shape an uploaded recording has (device prefix, time stamp, .json); anything else is refused. */
    private val uploadName = Regex("[A-Za-z0-9._-]{1,120}[.]json")

    /** The delete request for the uploaded recording called [fileName] (never a free-form query). */
    fun uploadPath(fileName: String): String {
        require(uploadName.matches(fileName)) { "Invalid file name" }
        return "rest/v1/phone_uploads?file_name=eq.${
            URLEncoder.encode(
                fileName,
                Charsets.UTF_8.name()
            )
        }"
    }

    /** Only catalog metadata can supply a multi-column order. No key means one preview page. */
    fun rowsPath(table: OnlineTable, offset: Long, limit: Int): String {
        val keys = table.sortColumns ?: listOf(table.sortColumn)
        require(offset >= 0 && limit in 1..PAGE_SIZE && (offset == 0L || !table.sortColumns.isNullOrEmpty()))
        require(keys.distinct().size == keys.size && keys.all(catalogName::matches))
        fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
        val relation = encode(rowsTable(table.name))
        val order = if (keys.isEmpty()) "" else "&order=" + keys.joinToString(",") { encode(it) }
        return "rest/v1/$relation?select=*$order&limit=$limit&offset=$offset"
    }

    /** Rejects arbitrary paths and query injection before percent-encoding each identifier. */
    fun rowsPath(table: String, column: String, offset: Long, limit: Int): String {
        require(identifier.matches(table) && identifier.matches(column)) { "Invalid identifier" }
        require(offset >= 0 && limit > 0) { "Invalid page" }
        val encodedTable = URLEncoder.encode(rowsTable(table), Charsets.UTF_8.name())
        val encodedColumn = URLEncoder.encode(column, Charsets.UTF_8.name())
        return "rest/v1/$encodedTable?select=*&order=$encodedColumn&limit=$limit&offset=$offset"
    }

    /** Returns an exact nonnegative total, rejecting malformed or inconsistent Content-Range headers. */
    fun total(contentRange: String?): Long? {
        val match = range.matchEntire(contentRange ?: return null) ?: return null
        val total = match.groupValues[3].toLongOrNull() ?: return null
        if (match.groupValues[1].isEmpty()) return total
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        return total.takeIf { start <= end && end < total }
    }

    /** Both password and refresh grants use this response shape; an incomplete session must never be accepted. */
    fun session(body: String, email: String, nowSeconds: Long): AdminSession {
        val value = json.parseToJsonElement(body).jsonObject
        val access = value.getValue("access_token").jsonPrimitive
        val refresh = value.getValue("refresh_token").jsonPrimitive
        val expiry = value["expires_at"]?.jsonPrimitive?.longOrNull
            ?: Math.addExact(
                nowSeconds,
                value.getValue("expires_in").jsonPrimitive.longOrNull ?: error("Invalid expiry")
            )
        require(access.isString && refresh.isString && access.content.isNotBlank() && refresh.content.isNotBlank() && expiry > nowSeconds) { "Invalid session" }
        return AdminSession(email, access.content, refresh.content, expiry)
    }

    /** Recognizes only known auth/RPC failures; unrelated backend errors retain their HTTP status. */
    fun failure(code: Int?, body: String, passwordGrant: Boolean = false): OnlineResult.Failure? {
        if (code == null) return OnlineResult.NoNetwork
        if (code in SUCCESS_MIN..SUCCESS_MAX) return null
        val value = try {
            json.parseToJsonElement(body).jsonObject
        } catch (_: IllegalArgumentException) {
            null
        }
        val errorCode = (value?.get("error_code") as? JsonPrimitive)?.content
        val sqlCode = (value?.get("code") as? JsonPrimitive)?.content
        val message = (value?.get("message") as? JsonPrimitive)?.content
        val authError = (value?.get("error") as? JsonPrimitive)?.content
        return when {
            code == UNAUTHORIZED || (passwordGrant && code == BAD_REQUEST && (errorCode == "invalid_credentials" || sqlCode == "invalid_credentials" || authError == "invalid_grant")) -> OnlineResult.WrongCredentials
            code == FORBIDDEN || (sqlCode == "P0001" && message == "not an administrator") -> OnlineResult.NotAdministrator
            else -> OnlineResult.Server(code)
        }
    }
}
