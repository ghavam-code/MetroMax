package ir.metromax.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.games.CompanionOpponent
import ir.metromax.games.Player
import ir.metromax.games.TicTacToe
import kotlinx.coroutines.delay

private const val REPLY_MS = 850L
private const val MAX_MESSAGES = 20
private val names = listOf(R.string.bot_ava, R.string.bot_radin, R.string.bot_nika)

/** Opens a clearly labelled local conversation; leaving the room disposes the pending turn. */
@Composable
internal fun CompanionPanel(count: Int, choose: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.bot_title), style = MaterialTheme.typography.titleMedium)
        Row {
            names.take(count).forEach { id ->
                TextButton(onClick = { choose(id) }) { Text(stringResource(id)) }
            }
        }
    }
}

/** Keeps practice moves and messages in memory and separate from the public chat transport and score outbox. */
@Composable
internal fun CompanionDialog(name: String, canChat: Boolean, canPlay: Boolean, close: () -> Unit) {
    var draft by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<String?>(null) }
    var game by remember { mutableStateOf<TicTacToe?>(null) }
    val lines = remember { mutableStateListOf<String>() }
    val me = stringResource(R.string.bot_me)
    val replies = listOf(R.string.bot_hi, R.string.bot_play, R.string.bot_trip, R.string.bot_other, R.string.bot_other2).map { stringResource(it) }
    LaunchedEffect(pending, canChat) {
        val message = pending ?: return@LaunchedEffect
        if (canChat) {
            delay(REPLY_MS)
            val index = when {
                "سلام" in message || "درود" in message -> 0
                "بازی" in message || "دوز" in message -> 1
                "سفر" in message || "مترو" in message -> 2
                else -> 3 + (lines.size / 2) % 2
            }
            lines.add("$name · ${replies[index]}")
            if (lines.size > MAX_MESSAGES) repeat(2) { lines.removeAt(0) }
        }
        pending = null
    }
    LaunchedEffect(game, canPlay) {
        val board = game ?: return@LaunchedEffect
        if (canPlay && !board.over && board.turn == Player.SECOND) {
            delay(REPLY_MS)
            game = CompanionOpponent.move(board)
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text(name) }, confirmButton = {
        TextButton(onClick = close) { Text(stringResource(R.string.common_cancel)) }
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.bot_intro))
            for (line in lines) Text(line)
            OutlinedTextField(draft, { draft = it.take(300) }, enabled = canChat,
                label = { Text(stringResource(R.string.chat_placeholder)) })
            TextButton(enabled = canChat && draft.isNotBlank() && pending == null, onClick = {
                lines.add("$me · ${draft.trim()}")
                pending = draft.trim()
                draft = ""
            }) { Text(stringResource(R.string.chat_send)) }
            val board = game
            if (canPlay && (board == null || board.over)) {
                if (board != null) Text(stringResource(when (board.winner) {
                    Player.FIRST -> R.string.bot_win
                    Player.SECOND -> R.string.bot_loss
                    null -> R.string.bot_draw
                }))
                TextButton(onClick = { game = board?.nextRound() ?: TicTacToe() }) { Text(stringResource(R.string.bot_invite)) }
            }
            if (board != null) {
                for (row in 0..2) Row {
                    for (col in 0..2) {
                        val cell = row * 3 + col
                        OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp),
                            enabled = canPlay && !board.over && board.turn == Player.FIRST && board.board[cell] == null,
                            onClick = { game = board.play(cell) }) {
                            Text(when (board.board[cell]) { Player.FIRST -> "×"; Player.SECOND -> "○"; null -> "·" })
                        }
                    }
                }
            }
        }
    })
}
