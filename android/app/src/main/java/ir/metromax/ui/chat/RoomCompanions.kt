package ir.metromax.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.chat.ChatMessage
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private const val FIRST_MS = 1_500L
private const val READ_MS = 85L
private const val PAUSE_MS = 1_500L

/** A finite local conversation, independent of passenger messages and never sent to the server. */
@Composable
internal fun roomCompanionMessages(roomId: String): List<ChatMessage> {
    val ava = stringResource(R.string.bot_ava)
    val radin = stringResource(R.string.bot_radin)
    val lines = androidx.compose.ui.res.stringArrayResource(R.array.chat_companion_lines)
    val messages = remember(roomId) { androidx.compose.runtime.mutableStateListOf<ChatMessage>() }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(roomId, lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            for (index in messages.size until lines.size) {
                delay(if (index == 0) FIRST_MS else PAUSE_MS + lines[index - 1].length * READ_MS)
                val first = index % 2 == 0
                messages.add(ChatMessage(roomId, lines[index], System.currentTimeMillis(), false,
                    if (first) ava else radin, false, avatar = if (first) 1 else 2))
            }
        }
    }
    return messages
}
