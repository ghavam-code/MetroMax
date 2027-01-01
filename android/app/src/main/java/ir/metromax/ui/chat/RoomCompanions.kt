package ir.metromax.ui.chat

import androidx.compose.runtime.*
import androidx.compose.ui.res.stringArrayResource
import androidx.lifecycle.repeatOnLifecycle
import ir.metromax.R
import ir.metromax.chat.ChatMessage
import ir.metromax.chat.bots.RoomScript
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.random.Random

/** Only the local room renders these messages. No server, notification or presence records. */
@Composable
internal fun roomCompanionMessages(roomId: String, lastPassenger: Long?, vm: ChatViewModel): List<ChatMessage> {
    val names = stringArrayResource(R.array.room_bot_names)
    val lines = stringArrayResource(R.array.chat_companion_lines)
    val script = RoomScript
    val turns = remember(lines.firstOrNull()) { script.turns(lines.toList(), script.speakers) }
    val store = vm.scripts
    val page = remember(roomId, turns) { vm.localPage(roomId, lines.first()) }
    val messages = page.messages
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(roomId, lifecycle, lastPassenger, turns) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            delay(script.quietDelay(lastPassenger, System.currentTimeMillis()))
            var index = page.next ?: store.position.first()?.takeIf { it in turns.indices }
                ?: (Random.nextInt(script.topics.size) * names.size)
            // A new room starts with a complete topic. A returning reader sees the actual prior lines.
            if (messages.isEmpty() && index % names.size != 0) {
                index = script.next(index - index % names.size + names.lastIndex)
            }
            while (true) {
                val turn = turns[index]
                delay(if (messages.isEmpty()) turns.first().delayMs else turn.delayMs)
                val actor = script.actor(index)
                messages.add(ChatMessage(roomId, turn.text, System.currentTimeMillis(), false,
                    names[actor], false, avatar = actor + 1))
                if (messages.size > script.visibleCount(messages.size)) messages.removeAt(0)
                index = script.next(index)
                page.next = index
                store.advance(index)
            }
        }
    }
    return messages.toList()
}
