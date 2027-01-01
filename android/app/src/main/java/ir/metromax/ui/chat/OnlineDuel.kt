package ir.metromax.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ir.metromax.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

private const val POLL_MS = 4_000L

/** Matchmaking is explicit; returning to the same room resumes the server board and rechecks every turn. */
@Composable
internal fun OnlineDuel(room: String, vm: ChatViewModel, companions: Boolean) {
    var opponent by rememberSaveable(room) { mutableStateOf("join") }
    var matchRequest by rememberSaveable(room) { mutableIntStateOf(0) }
    var playing by rememberSaveable(room) { mutableStateOf(false) }
    var id by rememberSaveable(room) { mutableLongStateOf(0L) }
    var state by remember(room) { mutableStateOf<JsonObject?>(null) }
    var offline by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(playing) { playing = false }
    val mutex = remember(room) { Mutex() }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    suspend fun update(action: String, cell: Int = -1, revision: Int = -1) = mutex.withLock {
        val result = vm.duel(room, action, id, cell, revision)
        offline = result == null
        if (result != null) {
            if ("error" in result) {
                id = 0; playing = false
            }
            state = result
            result["id"]?.jsonPrimitive?.longOrNull?.let { id = it }
        }
    }
    LaunchedEffect(room, playing, matchRequest, lifecycle) {
        if (playing) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                update(if (id == 0L) opponent else "read")
                delay(POLL_MS)
            }
        }
    }
    Column {
        val board = state?.get("board")?.jsonPrimitive?.contentOrNull
        val mine = state?.get("mine")?.jsonPrimitive?.contentOrNull
        val winner = state?.get("winner")?.jsonPrimitive?.contentOrNull
        val ready = state?.get("ready")?.jsonPrimitive?.booleanOrNull == true
        val n = board?.count { it != '.' } ?: 0
        val finished = winner != null || n == 9
        val myTurn = ready && !finished && (if (n % 2 == 0) "X" else "O") == mine
        if (!playing || finished) {
            if (!playing && state?.containsKey("error") == true) Text(stringResource(R.string.duel_unavailable))
            val opponents = if (companions) listOf(
                "join" to R.string.duel_online_join,
                "bot1" to R.string.bot_ava, "bot2" to R.string.bot_radin
            ) else listOf("join" to R.string.duel_online_join)
            for ((action, label) in opponents) Button(onClick = {
                opponent = action
                id = 0
                state = null
                playing = true
                matchRequest++
            }) {
                Text(stringResource(label))
            }
        }
        if (playing) {
            Text(
                stringResource(
                    when {
                        offline -> R.string.duel_reconnecting
                        winner == mine && winner != null -> R.string.duel_won_online
                        winner != null -> R.string.duel_lost_online
                        finished -> R.string.duel_draw_online
                        !ready -> R.string.duel_wait_player
                        myTurn -> R.string.duel_your_move
                        else -> R.string.duel_their_move
                    }
                )
            )
            if (board?.length == 9 && ready) repeat(3) { row ->
                Row {
                    repeat(3) { col ->
                        val cell = row * 3 + col
                        Button(
                            onClick = { scope.launch { update("move", cell, n) } },
                            enabled = !offline && myTurn && board[cell] == '.',
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (board[cell] == '.') "·" else board[cell].toString())
                        }
                    }
                }
            }
        }
    }
}
