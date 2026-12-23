package ir.metromax.ui.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Grid3x3
import androidx.compose.material.icons.filled.Grid4x4
import androidx.compose.material.icons.filled.ViewComfy
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.games.DotsAndBoxes
import ir.metromax.games.Morris
import ir.metromax.games.Player
import ir.metromax.games.Reversi
import ir.metromax.games.TicTacToe
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.components.ChoiceRow
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.SectionTitle
import ir.metromax.util.format.persianDigits
import kotlin.collections.component1
import kotlin.collections.component2
import kotlin.collections.count
import kotlin.collections.filterNot
import kotlin.collections.forEach
import kotlin.collections.listOf
import kotlin.sequences.count
import kotlin.sequences.filterNot
import kotlin.text.count
import kotlin.text.filterNot

/** The games for two on one phone (owner, Dec 2026). */
enum class DuelGame(val title: Int, val hint: Int, val icon: ImageVector) {
    SUDOKU(R.string.duel_sudoku, R.string.duel_sudoku_hint, Icons.Default.ViewComfy),
    TIC_TAC_TOE(R.string.duel_ttt, R.string.duel_ttt_hint, Icons.Default.Close),
    MORRIS(R.string.duel_morris, R.string.duel_morris_hint, Icons.Default.Grid3x3),
    REVERSI(R.string.duel_reversi, R.string.duel_reversi_hint, Icons.Default.Contrast),
    DOTS(R.string.duel_dots, R.string.duel_dots_hint, Icons.Default.Grid4x4),
}

/** The choice of games, in the chat and games section. */
@Composable
fun DuelMenuCard(onOpen: (DuelGame) -> Unit, modifier: Modifier = Modifier) {
    // A drawer: shut, it takes one row of the chat.
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard(modifier = modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle(stringResource(R.string.duel_section), Modifier.weight(1f))
            Icon(
                if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (open) DuelGame.entries.filterNot { it == DuelGame.SUDOKU }.forEach { game ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(game) }
                    .heightIn(min = 60.dp)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(game.icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(game.title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(game.hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** One game on the whole section; back returns to the games' list. */
@Composable
fun DuelScreen(game: DuelGame, vm: GamesViewModel, onClose: () -> Unit) {
    val board = when (game) {
        DuelGame.TIC_TAC_TOE -> vm.ticTacToe
        DuelGame.MORRIS -> vm.morris
        DuelGame.REVERSI -> vm.reversi
        DuelGame.DOTS -> vm.dots
        DuelGame.SUDOKU -> null
    }
    androidx.compose.runtime.LaunchedEffect(game, vm.botGame, board) {
        if (vm.botGame == game) {
            kotlinx.coroutines.delay(BOT_TURN_DELAY_MS)
            vm.playBot(game)
        }
    }
    BackHandler(onBack = onClose)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    stringResource(R.string.duel_back)
                )
            }
            Text(
                stringResource(game.title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
        }
        when (game) {
            DuelGame.SUDOKU -> SudokuPlay(vm)
            DuelGame.TIC_TAC_TOE -> TicTacToePlay(vm)
            DuelGame.MORRIS -> MorrisPlay(vm)
            DuelGame.REVERSI -> ReversiPlay(vm)
            DuelGame.DOTS -> DotsPlay(vm)
        }
    }
}

@Composable
private fun SudokuPlay(vm: GamesViewModel) {
    val duel = vm.sudoku
    if (duel == null) {
        Text(
            stringResource(R.string.duel_sudoku_rules),
            style = MaterialTheme.typography.bodyMedium
        )
        if (vm.generating) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) { CircularProgressIndicator() }
        } else {
            Text(stringResource(R.string.duel_level), style = MaterialTheme.typography.titleMedium)
            LEVELS.forEach { (label, holes) ->
                Button(
                    onClick = { vm.newSudoku(holes) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                ) {
                    Text(stringResource(label), textAlign = TextAlign.Center)
                }
            }
        }
        return
    }
    ScoreBar(
        pluralStringResource(R.plurals.duel_points, duel.scoreFirst, persianDigits(duel.scoreFirst)),
        pluralStringResource(R.plurals.duel_points, duel.scoreSecond, persianDigits(duel.scoreSecond)),
        duel.turn.takeUnless { duel.over },
    )
    val winner = duel.winner
    when {
        winner != null -> StatusLine(
            stringResource(R.string.duel_won, playerName(winner)),
            winner.color.readable()
        )

        duel.over -> StatusLine(stringResource(R.string.duel_draw))
        vm.selectedCell == null -> StatusLine(
            stringResource(
                R.string.duel_pick_cell,
                playerName(duel.turn)
            )
        )

        else -> StatusLine(stringResource(R.string.duel_pick_digit, playerName(duel.turn)))
    }
    SudokuBoard(duel, vm.selectedCell) { vm.selectedCell = it }
    DigitPad(enabled = vm.selectedCell != null && !duel.over, onDigit = vm::playDigit)
    OutlinedButton(onClick = vm::leaveSudoku, modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.duel_new_game)
        )
    }
}

@Composable
private fun TicTacToePlay(vm: GamesViewModel) {
    val game = vm.ticTacToe
    ScoreBar(
        stringResource(R.string.duel_cross_wins, persianDigits(game.winsFirst)),
        stringResource(R.string.duel_circle_wins, persianDigits(game.winsSecond)),
        game.turn.takeUnless { game.over },
    )
    val winner = game.winner
    when {
        winner != null -> StatusLine(
            stringResource(R.string.duel_won, playerName(winner)),
            winner.color.readable()
        )

        game.over -> StatusLine(stringResource(R.string.duel_draw))
        else -> StatusLine(stringResource(R.string.duel_turn, playerName(game.turn)))
    }
    TicTacToeBoard(game) {
        if (vm.botGame != DuelGame.TIC_TAC_TOE || game.turn == Player.FIRST) vm.ticTacToe =
            game.play(it)
    }
    Text(
        pluralStringResource(R.plurals.duel_draws, game.draws, persianDigits(game.draws)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    ActionRow(
        { m ->
            Button(
                onClick = { vm.ticTacToe = vm.ticTacToe.nextRound() },
                modifier = m.heightIn(min = 52.dp)
            ) {
                Text(stringResource(R.string.duel_next_round), textAlign = TextAlign.Center)
            }
        },
        { m ->
            OutlinedButton(
                onClick = { vm.ticTacToe = TicTacToe() },
                modifier = m.heightIn(min = 52.dp)
            ) {
                Text(stringResource(R.string.duel_reset), textAlign = TextAlign.Center)
            }
        },
    )
}

@Composable
private fun MorrisPlay(vm: GamesViewModel) {
    val game = vm.morris

    @Composable
    fun detail(p: Player) = stringResource(
        R.string.duel_pieces,
        persianDigits(game.toPlace(p)),
        persianDigits(game.onBoard(p))
    )
    ScoreBar(detail(Player.FIRST), detail(Player.SECOND), game.turn.takeIf { game.winner == null })
    val winner = game.winner
    when {
        winner != null -> StatusLine(
            stringResource(R.string.duel_won, playerName(winner)),
            winner.color.readable()
        )

        game.removing -> StatusLine(
            stringResource(R.string.duel_take, playerName(game.turn)),
            MaterialTheme.colorScheme.error
        )

        game.placing -> StatusLine(stringResource(R.string.duel_place, playerName(game.turn)))
        game.flies(game.turn) -> StatusLine(
            stringResource(
                R.string.duel_fly,
                playerName(game.turn)
            )
        )

        else -> StatusLine(stringResource(R.string.duel_move, playerName(game.turn)))
    }
    MorrisBoard(game) {
        if (vm.botGame != DuelGame.MORRIS || game.turn == Player.FIRST) vm.morris = game.tap(it)
    }
    OutlinedButton(onClick = { vm.morris = Morris() }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.duel_new_game))
    }
    Text(
        stringResource(R.string.duel_morris_rules),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ReversiPlay(vm: GamesViewModel) {
    val game = vm.reversi
    ScoreBar(
        pluralStringResource(
            R.plurals.duel_pieces_count,
            game.count(Player.FIRST),
            persianDigits(game.count(Player.FIRST)),
        ),
        pluralStringResource(
            R.plurals.duel_pieces_count,
            game.count(Player.SECOND),
            persianDigits(game.count(Player.SECOND)),
        ),
        game.turn.takeUnless { game.over },
    )
    val winner = game.winner
    val passed = game.passed
    when {
        winner != null -> StatusLine(
            stringResource(R.string.duel_won, playerName(winner)),
            winner.color.readable()
        )

        game.over -> StatusLine(stringResource(R.string.duel_draw))
        passed != null -> StatusLine(
            stringResource(
                R.string.duel_passed,
                playerName(passed),
                playerName(game.turn)
            )
        )

        else -> StatusLine(stringResource(R.string.duel_turn, playerName(game.turn)))
    }
    ReversiBoard(game) {
        if (vm.botGame != DuelGame.REVERSI || game.turn == Player.FIRST) vm.reversi = game.play(it)
    }
    OutlinedButton(onClick = { vm.reversi = Reversi() }, modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.duel_new_game)
        )
    }
    Text(
        stringResource(R.string.duel_reversi_rules),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun DotsPlay(vm: GamesViewModel) {
    val game = vm.dots
    ScoreBar(
        pluralStringResource(
            R.plurals.duel_boxes_count,
            game.count(Player.FIRST),
            persianDigits(game.count(Player.FIRST)),
        ),
        pluralStringResource(
            R.plurals.duel_boxes_count,
            game.count(Player.SECOND),
            persianDigits(game.count(Player.SECOND)),
        ),
        game.turn.takeUnless { game.over },
    )
    val winner = game.winner
    when {
        winner != null -> StatusLine(
            stringResource(R.string.duel_won, playerName(winner)),
            winner.color.readable()
        )

        game.over -> StatusLine(stringResource(R.string.duel_draw))
        else -> StatusLine(stringResource(R.string.duel_draw_line, playerName(game.turn)))
    }
    DotsBoard(game) {
        if (vm.botGame != DuelGame.DOTS || game.turn == Player.FIRST) vm.dots = game.draw(it)
    }
    // Another size starts a new game.
    val small = stringResource(R.string.duel_size, persianDigits(SMALL_DOTS))
    val large = stringResource(R.string.duel_size, persianDigits(LARGE_DOTS))
    ChoiceRow(
        options = listOf(small, large),
        selected = if (game.size == LARGE_DOTS) 1 else 0,
        onSelect = { i -> vm.dots = DotsAndBoxes(size = if (i == 1) LARGE_DOTS else SMALL_DOTS) },
    )
    OutlinedButton(
        onClick = { vm.dots = DotsAndBoxes(size = vm.dots.size) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(stringResource(R.string.duel_new_game))
    }
    Text(
        stringResource(R.string.duel_dots_rules),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** Boxes on a side of the two dots boards. */
private const val SMALL_DOTS = 4
private const val BOT_TURN_DELAY_MS = 450L
private const val LARGE_DOTS = 6

/** The player's colour as text on the page: the yellow is unreadable on the light theme's white. */
@Composable
private fun Color.readable() =
    if (MaterialTheme.colorScheme.background.red > 0.5f) MaterialTheme.colorScheme.onSurface else this

/** Level name and how many cells are left empty. */
private val LEVELS =
    listOf(R.string.duel_easy to 34, R.string.duel_medium to 44, R.string.duel_hard to 51)
