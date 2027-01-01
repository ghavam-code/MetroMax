package ir.metromax.online

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Parse delta seconds and HTTP dates. Invalid or elapsed hints leave WorkManager's backoff in control. */
internal object RetryAfter {
    private const val SECOND_MS = 1000L

    fun until(header: String?, now: Long): Long? {
        val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val deadline = runCatching {
            if (value.all { it in '0'..'9' }) Math.addExact(now, Math.multiplyExact(value.toLong(), SECOND_MS))
            else ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }.getOrNull()
        return deadline?.takeIf { it > now }
    }
}
