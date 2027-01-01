package ir.metromax.chat

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.chatStore: DataStore<Preferences> by preferencesDataStore(
    name = "chat",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() })

/** Stores the selected room separately from the local, opt-in conversation setting. */
class ChatRoomStore(private val context: Context) {
    private val bots = androidx.datastore.preferences.core.booleanPreferencesKey("local_companions")
    private val cursor = androidx.datastore.preferences.core.intPreferencesKey("script_position")
    val botsEnabled = context.chatStore.data.map { it[bots] ?: false }
    suspend fun enableBots(enabled: Boolean) = context.chatStore.edit { it[bots] = enabled }

    /** Only an integer is kept. No itinerary, message or room identifier is needed for the script. */
    val position = context.chatStore.data.map { it[cursor] }
    suspend fun advance(next: Int) = context.chatStore.edit { it[cursor] = next }

    private val key = stringPreferencesKey("joined_room")

    val joined: Flow<ChatRoom?> = context.chatStore.data.map { p -> p[key]?.let(::decode) }

    suspend fun join(room: ChatRoom) = context.chatStore.edit { it[key] = encode(room) }
    suspend fun leave() = context.chatStore.edit { it.remove(key) }

    private fun encode(r: ChatRoom) = listOf(
        r.kind.name,
        r.id,
        r.lineId.orEmpty(),
        r.stationId?.toString().orEmpty(),
        r.tripNo?.toString().orEmpty()
    )
        .joinToString("\u001F")

    private fun decode(s: String): ChatRoom? {
        val f = s.split('\u001F')
        if (f.size != 5) return null
        val kind = runCatching { ChatRoom.Kind.valueOf(f[0]) }.getOrNull() ?: return null
        return ChatRoom(f[1], kind, f[2].ifEmpty { null }, f[3].toIntOrNull(), f[4].toIntOrNull())
    }
}
