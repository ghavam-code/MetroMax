package ir.metromax.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringArrayResource
import ir.metromax.R
import ir.metromax.chat.ChatMessage
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

import ir.metromax.chat.bots.RoomScript

/** Only the local room renders these messages. No server, notification or presence records. */
@Composable
internal fun roomCompanionMessages(roomId: String, lastPassenger: Long? = null, disabled: Set<String> = emptySet()): List<ChatMessage> {
    val names = stringArrayResource(R.array.room_bot_names)
    val lines = stringArrayResource(R.array.chat_companion_lines)
    val turns = remember(roomId, names.size, disabled) {
        val cast = if (names.size == RoomScript.speakers.size) RoomScript.speakers else listOf("ali", "zahra")
        RoomScript.turns(lines.toList(), cast, disabled)
    }
    val messages = remember(roomId, turns) { androidx.compose.runtime.mutableStateListOf<ChatMessage>() }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(roomId, lifecycle, lastPassenger, turns) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            delay(RoomScript.quietDelay(lastPassenger, System.currentTimeMillis()))
            for (index in messages.size until turns.size) {
                val turn = turns[index]
                delay(turn.delayMs)
                messages.add(ChatMessage(roomId, turn.text, System.currentTimeMillis(), false,
                    names[turn.speaker], false, avatar = turn.speaker + 1))
            }
        }
    }
    return messages.takeLast(RoomScript.visibleCount(messages.size))
}
