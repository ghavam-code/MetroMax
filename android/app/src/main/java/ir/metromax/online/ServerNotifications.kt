package ir.metromax.online

import android.content.Context
import androidx.core.app.NotificationCompat
import ir.metromax.inbox.InboxCenter
import ir.metromax.inbox.InboxKind
import ir.metromax.notify.Notifications
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** One per-user row from [app_notifications]. */
data class ServerNotification(
    val id: Long,
    val title: String,
    val body: String,
    val at: Long,
) {
    companion object {
        fun parseList(text: String): List<ServerNotification> = runCatching {
            val root = Json.parseToJsonElement(text)
            val rows = when (root) {
                is JsonArray -> root
                is JsonObject -> root["notifications"] as? JsonArray ?: return emptyList()
                else -> return emptyList()
            }
            rows.mapNotNull { item ->
                val o = item as? JsonObject ?: return@mapNotNull null
                val id = o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val title = o["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val body = o["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isEmpty() || body.isEmpty()) return@mapNotNull null
                ServerNotification(id, title, body, parseTime(o["created_at"]?.jsonPrimitive?.contentOrNull))
            }
        }.getOrDefault(emptyList())

        private fun parseTime(raw: String?): Long {
            if (raw.isNullOrBlank()) return System.currentTimeMillis()
            return try {
                Instant.parse(raw).toEpochMilli()
            } catch (_: DateTimeParseException) {
                try {
                    OffsetDateTime.parse(raw.replace(' ', 'T')).toInstant().toEpochMilli()
                } catch (_: DateTimeParseException) {
                    System.currentTimeMillis()
                }
            }
        }
    }
}

/** Pulls personal server notifications into the in-app inbox (and one phone notice for the newest). */
object NotificationInbox {
    suspend fun apply(context: Context, inbox: InboxCenter, rows: List<ServerNotification>): Int {
        var added = 0
        var newest: ServerNotification? = null
        for (row in rows.sortedByDescending { it.at }) {
            if (inbox.add(idOf(row.id), InboxKind.SERVER, row.title, row.body, row.at)) {
                added++
                if (newest == null) newest = row
            }
        }
        newest?.let { row ->
            Notifications.post(
                context,
                Notifications.ID_ANNOUNCEMENT,
                Notifications.builder(
                    context,
                    Notifications.CHANNEL_NEWS,
                    row.title,
                    row.body,
                    priority = NotificationCompat.PRIORITY_DEFAULT,
                    category = null,
                ),
            )
        }
        return added
    }

    fun idOf(notificationId: Long) = "notif_$notificationId"
}
