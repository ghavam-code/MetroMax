package ir.metromax.ui.chat

import androidx.compose.runtime.*
import androidx.compose.ui.res.stringArrayResource
import androidx.lifecycle.repeatOnLifecycle
import ir.metromax.R
import ir.metromax.chat.ChatMessage
import ir.metromax.chat.bots.RoomScript
import ir.metromax.chat.bots.RoomIntroductions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.random.Random

/** Only the local room renders these messages. No server, notification or presence records. */
@Composable
internal fun roomCompanionMessages(roomId: String, lastPassenger: Long?, vm: ChatViewModel, expiresAt: Long?): List<ChatMessage> {
    val lines = stringArrayResource(R.array.chat_companion_lines)
    val sample = lines.first()
    val page = remember(roomId, sample) { vm.localPage(roomId, sample) }
    val progress = remember(roomId) { vm.introduction(roomId) }
    return roomCompanionMessages(roomId, lastPassenger, page, { vm.scripts.position.first() },
        { vm.scripts.advance(it) }, lines, progress, expiresAt)
}

/** A local page owns the visible turns. Only the cursor is persisted between visits. */
@Composable
internal fun roomCompanionMessages(
    roomId: String,
    lastPassenger: Long?,
    page: ChatViewModel.LocalPage,
    position: suspend () -> Int?,
    advance: suspend (Int) -> Unit,
    lines: Array<String> = stringArrayResource(R.array.chat_companion_lines),
    progress: RoomIntroductions.Progress = remember(roomId) { RoomIntroductions.Progress() },
    expiresAt: Long? = null,
): List<ChatMessage> {
    val names = stringArrayResource(R.array.room_bot_names)
    val script = RoomScript
    val turns = remember(lines.firstOrNull()) { script.turns(lines.toList(), script.speakers) }
    val messages = page.messages
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(roomId, lifecycle, lastPassenger, turns, expiresAt) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            if (progress.complete) return@repeatOnLifecycle
            delay(script.quietDelay(lastPassenger, System.currentTimeMillis()))
            var index = progress.next ?: position()?.takeIf { it in turns.indices }
                ?: (Random.nextInt(script.topics.size) * names.size)
            // A new room starts with a complete topic. A returning reader sees the actual prior lines.
            if (progress.count == 0 && index % names.size != 0) {
                index = script.next(index - index % names.size + names.lastIndex)
            }
            while (!progress.complete) {
                val turn = turns[index]
                delay(if (messages.isEmpty()) turns.first().delayMs else turn.delayMs)
                if (expiresAt != null && System.currentTimeMillis() >= expiresAt) return@repeatOnLifecycle
                val actor = script.actor(index)
                messages.add(ChatMessage(roomId, turn.text, System.currentTimeMillis(), false,
                    names[actor], false, avatar = actor + 1))
                progress.delivered(index)?.let { advance(it) }
                index = script.next(index)
            }
        }
    }
    return messages.toList()
}
