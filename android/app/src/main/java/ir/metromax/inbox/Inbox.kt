package ir.metromax.inbox

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a notification is about (the screen shows an icon and a colour per kind). */
object InboxKind {
    const val INVITE_JOINED = "invite_joined"
    const val INVITE_PURCHASED = "invite_purchased"
    const val MISSION = "mission"
    const val INFO = "info"
    /** A message the owner published for everyone (or a chosen audience) in the online announcement table. */
    const val ANNOUNCEMENT = "announcement"
    /** A personal row from the online notification table for this account. */
    const val SERVER = "server"
}

/** One notification in the app's own notification section (not the phone's notification shade). */
@Serializable
data class InboxMessage(
    /** Identifies the event: the same event is never listed twice. */
    val id: String,
    val kind: String,
    val title: String,
    val text: String,
    val at: Long,
    val read: Boolean = false,
)

@Serializable
data class InboxState(val items: List<InboxMessage> = emptyList())

private val Context.inboxStore: DataStore<Preferences> by preferencesDataStore(
    name = "inbox", corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * The app's notification section: messages the app (and later the server) put there, newest first, at most
 * [MAX_KEPT]. A message can be added from anywhere; each is kept until it is pushed out by newer ones.
 */
class InboxCenter(private val scope: CoroutineScope, private val context: Context) {
    private val key = stringPreferencesKey("state")
    private val json = Json { ignoreUnknownKeys = true }

    val messages: Flow<List<InboxMessage>> = context.inboxStore.data.map { decode(it[key]).items }

    /** How many are not read yet (the badge in the menu). */
    val unread: StateFlow<Int> =
        messages.map { list -> list.count { !it.read } }.stateIn(scope, SharingStarted.Eagerly, 0)

    /** Adds a message unless one with this [id] exists. Returns true when it was new (the caller may then act on the event once). */
    suspend fun add(
        id: String,
        kind: String,
        title: String,
        text: String,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        var added = false
        context.inboxStore.edit { p ->
            val state = decode(p[key])
            if (state.items.any { it.id == id }) return@edit
            added = true
            p[key] = json.encodeToString(
                InboxState.serializer(),
                InboxState(
                    (listOf(InboxMessage(id, kind, title, text, now)) + state.items).take(
                        MAX_KEPT
                    )
                )
            )
        }
        return added
    }

    fun markAllRead() {
        scope.launch {
            runCatching {
                context.inboxStore.edit { p ->
                    val state = decode(p[key])
                    if (state.items.none { !it.read }) return@edit
                    p[key] = json.encodeToString(
                        InboxState.serializer(),
                        InboxState(state.items.map { it.copy(read = true) })
                    )
                }
            }
        }
    }

    private fun decode(text: String?): InboxState =
        text?.let { runCatching { json.decodeFromString(InboxState.serializer(), it) }.getOrNull() }
            ?: InboxState()

    companion object {
        const val MAX_KEPT = 100
    }
}
