package ir.metromax.ui.games

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.metromax.games.DotsAndBoxes
import ir.metromax.games.Morris
import ir.metromax.games.Reversi
import ir.metromax.games.Sudoku
import ir.metromax.games.SudokuDuel
import ir.metromax.games.TicTacToe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The games for two on one phone: they stay while the person looks at another section. */
class GamesViewModel : ViewModel() {
    var sudoku by mutableStateOf<SudokuDuel?>(null)
        private set
    var generating by mutableStateOf(false)
        private set
    var selectedCell by mutableStateOf<Int?>(null)
    var ticTacToe by mutableStateOf(TicTacToe())
    var morris by mutableStateOf(Morris())
    var reversi by mutableStateOf(Reversi())
    var dots by mutableStateOf(DotsAndBoxes())
    var botGame by mutableStateOf<DuelGame?>(null)
        private set

    /** Starts a fresh board when changing the type of opponent. */
    fun chooseOpponent(game: DuelGame, bot: Boolean) {
        if ((botGame == game) != bot) when (game) {
            DuelGame.TIC_TAC_TOE -> ticTacToe = TicTacToe()
            DuelGame.MORRIS -> morris = Morris()
            DuelGame.REVERSI -> reversi = Reversi()
            DuelGame.DOTS -> dots = DotsAndBoxes(size = dots.size)
            DuelGame.SUDOKU -> Unit
        }
        botGame = game.takeIf { bot }
    }

    /** Only the selected board is advanced by the bot. */
    fun playBot(game: DuelGame) {
        if (botGame != game) return
        when (game) {
            DuelGame.TIC_TAC_TOE -> ticTacToe = ir.metromax.games.CompanionOpponent.move(ticTacToe)
            DuelGame.MORRIS -> morris = ir.metromax.games.DuelBot.move(morris)
            DuelGame.REVERSI -> reversi = ir.metromax.games.DuelBot.move(reversi)
            DuelGame.DOTS -> dots = ir.metromax.games.DuelBot.move(dots)
            DuelGame.SUDOKU -> Unit
        }
    }

    /** A new sudoku with [holes] empty cells, made off the main thread. */
    fun newSudoku(holes: Int) {
        if (generating) return
        generating = true
        viewModelScope.launch {
            val puzzle = withContext(Dispatchers.Default) { Sudoku.generate(holes) }
            sudoku = SudokuDuel(puzzle)
            selectedCell = null
            generating = false
        }
    }

    fun playDigit(digit: Int) {
        val cell = selectedCell ?: return
        sudoku = sudoku?.play(cell, digit)
        if (sudoku?.board?.getOrNull(cell) != 0) selectedCell = null
    }

    /** Back to the level choice. */
    fun leaveSudoku() {
        sudoku = null
        selectedCell = null
    }
}
