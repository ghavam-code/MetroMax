package ir.metromax.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.chat.ChatMessage
import kotlinx.coroutines.delay

private const val REPLY_DELAY_MS = 850L

/** Adds labelled local companions to the room timeline. Identical passenger messages elicit the same replies offline. */
@Composable
internal fun roomCompanionMessages(
    roomId: String,
    messages: List<ChatMessage>,
    count: Int
): List<ChatMessage> {
    val ava = stringResource(R.string.bot_ava)
    val radin = stringResource(R.string.bot_radin)
    val entered = remember(roomId) { System.currentTimeMillis() }
    val last = messages.maxByOrNull { it.sentAt }
    val anchor = last?.sentAt ?: entered
    var visibleThrough by remember(
        roomId,
        anchor
    ) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(roomId, anchor) {
        for (turn in 1..count.coerceIn(0, 2)) {
            delay((anchor + turn * REPLY_DELAY_MS - System.currentTimeMillis()).coerceAtLeast(0))
            visibleThrough = System.currentTimeMillis()
        }
    }
    val greeting = stringResource(R.string.bot_hi)
    val game = stringResource(R.string.bot_room_game)
    val travel = stringResource(R.string.bot_trip)
    val opening = stringResource(R.string.bot_room_open)
    val second = stringResource(R.string.bot_room_answer)
    return buildList {
        fun append(sender: String, text: String, at: Long) {
            if (at <= visibleThrough) add(ChatMessage(roomId, text, at, false, sender, false))
        }
        if (messages.isEmpty()) {
            append(ava, opening, entered + REPLY_DELAY_MS)
            if (count >= 2) append(radin, second, entered + 2 * REPLY_DELAY_MS)
        }
        for (message in messages) {
            val reply = when {
                "بازی" in message.text || "دوز" in message.text -> game
                "سلام" in message.text -> greeting
                else -> travel
            }
            val sender = if (count >= 2 && message.sentAt % 2 == 0L) radin else ava
            append(sender, reply, message.sentAt + REPLY_DELAY_MS)
        }
    }
}
