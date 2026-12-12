package ir.metromax.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.games.CompanionOpponent
import ir.metromax.games.Player
import ir.metromax.games.TicTacToe
import kotlinx.coroutines.delay

private const val REPLY_MS = 850L
private val names = listOf(R.string.bot_ava, R.string.bot_radin, R.string.bot_nika)

/** Selects a named local opponent for an offline practice game. */
@Composable
internal fun CompanionPanel(count: Int, choose: (Int) -> Unit) {
    Column(Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.bot_title), style = MaterialTheme.typography.titleMedium)
        Row {
            names.take(count).forEach { id ->
                TextButton(onClick = { choose(id) }) { Text(stringResource(id)) }
            }
        }
    }
}

/** Opens a practice board immediately and discards it when the passenger leaves. */
@Composable
internal fun CompanionDialog(name: String, canPlay: Boolean, close: () -> Unit) {
    var game by remember { mutableStateOf<TicTacToe?>(TicTacToe()) }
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
            val board = game
            if (canPlay && (board == null || board.over)) {
                if (board != null) Text(
                    stringResource(
                        when (board.winner) {
                            Player.FIRST -> R.string.bot_win
                            Player.SECOND -> R.string.bot_loss
                            null -> R.string.bot_draw
                        }
                    )
                )
                TextButton(onClick = { game = board?.nextRound() ?: TicTacToe() }) {
                    Text(
                        stringResource(R.string.bot_invite)
                    )
                }
            }
            if (board != null) {
                for (row in 0..2) Row {
                    for (col in 0..2) {
                        val cell = row * 3 + col
                        OutlinedButton(
                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp),
                            enabled = canPlay && !board.over && board.turn == Player.FIRST && board.board[cell] == null,
                            onClick = { game = board.play(cell) }) {
                            Text(
                                when (board.board[cell]) {
                                    Player.FIRST -> "×"; Player.SECOND -> "○"; null -> "·"
                                }
                            )
                        }
                    }
                }
            }
        }
    })
}
