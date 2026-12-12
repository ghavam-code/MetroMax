package ir.metromax.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import ir.metromax.games.Morris
import ir.metromax.games.Player
import ir.metromax.games.TicTacToe

private fun Modifier.board() =
    fillMaxWidth()
        .aspectRatio(1f)
        .clip(RoundedCornerShape(18.dp))
        .background(BoardGround)
        .padding(12.dp)

/** The 3x3 board: crosses for the first player, circles for the second, the winning line struck through. */
@Composable
internal fun TicTacToeBoard(game: TicTacToe, onTap: (Int) -> Unit) {
    val tap by rememberUpdatedState(onTap)
    Canvas(
        Modifier
            .board()
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val col = (p.x / (size.width / 3f)).toInt().coerceIn(0, 2)
                    val row = (p.y / (size.height / 3f)).toInt().coerceIn(0, 2)
                    // The canvas is not mirrored for right-to-left: columns run as drawn.
                    tap(row * 3 + col)
                }
            },
    ) {
        val cell = size.width / 3f
        val grid = 4.dp.toPx()
        for (i in 1..2) {
            drawLine(
                BoardLine,
                Offset(cell * i, cell * 0.08f),
                Offset(cell * i, size.height - cell * 0.08f),
                grid,
                StrokeCap.Round
            )
            drawLine(
                BoardLine,
                Offset(cell * 0.08f, cell * i),
                Offset(size.width - cell * 0.08f, cell * i),
                grid,
                StrokeCap.Round
            )
        }
        val won = game.line.orEmpty()
        for (i in 0..8) {
            val player = game.board[i] ?: continue
            val centre = Offset((i % 3 + 0.5f) * cell, (i / 3 + 0.5f) * cell)
            if (won.isNotEmpty() && i in won) drawRoundedCell(
                centre,
                cell,
                player.color.copy(alpha = 0.18f)
            )
            mark(player, centre, cell * 0.27f, 9.dp.toPx())
        }
        if (won.size == 3) {
            fun centre(i: Int) = Offset((i % 3 + 0.5f) * cell, (i / 3 + 0.5f) * cell)
            drawLine(Color.White, centre(won[0]), centre(won[2]), 6.dp.toPx(), StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawRoundedCell(centre: Offset, cell: Float, color: Color) {
    val side = cell * 0.86f
    drawRoundRect(
        color,
        centre - Offset(side / 2, side / 2),
        Size(side, side),
        CornerRadius(side * 0.18f)
    )
}

private fun DrawScope.mark(player: Player, centre: Offset, r: Float, width: Float) {
    if (player == Player.FIRST) {
        drawLine(
            player.color,
            centre + Offset(-r, -r),
            centre + Offset(r, r),
            width,
            StrokeCap.Round
        )
        drawLine(
            player.color,
            centre + Offset(r, -r),
            centre + Offset(-r, r),
            width,
            StrokeCap.Round
        )
    } else {
        drawCircle(player.color, r * 1.1f, centre, style = Stroke(width))
    }
}

/** The three squares with their 24 points; the chosen piece, where it may go and what may be taken are marked. */
@Composable
internal fun MorrisBoard(game: Morris, onTap: (Int) -> Unit) {
    val tap by rememberUpdatedState(onTap)
    Canvas(
        Modifier
            .board()
            .padding(6.dp)
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val step = size.width / 6f
                    val nearest = Morris.PLACES.indices.minByOrNull { i ->
                        val (c, r) = Morris.PLACES[i]
                        (Offset(c * step, r * step) - p).getDistance()
                    } ?: return@detectTapGestures
                    val (c, r) = Morris.PLACES[nearest]
                    if ((Offset(c * step, r * step) - p).getDistance() <= step * 0.55f) tap(nearest)
                }
            },
    ) {
        val step = size.width / 6f
        fun at(i: Int) = Offset(Morris.PLACES[i].first * step, Morris.PLACES[i].second * step)
        for (line in Morris.LINES) drawLine(
            BoardLine,
            at(line.first()),
            at(line.last()),
            4.dp.toPx(),
            StrokeCap.Round
        )
        val radius = step * 0.3f
        val targets = game.selected?.let(game::movesFrom)?.toSet().orEmpty()
        val takable = game.takable().toSet()
        for (i in 0 until Morris.POINTS) {
            val piece = game.board[i]
            if (piece == null) {
                drawCircle(BoardLine, step * 0.09f, at(i))
                if (i in targets) drawCircle(
                    game.turn.color,
                    step * 0.17f,
                    at(i),
                    style = Stroke(3.dp.toPx())
                )
                continue
            }
            drawCircle(Color.Black.copy(alpha = 0.35f), radius, at(i) + Offset(0f, 3.dp.toPx()))
            drawCircle(piece.color, radius, at(i))
            drawCircle(
                Color.White.copy(alpha = 0.35f),
                radius * 0.55f,
                at(i),
                style = Stroke(2.dp.toPx())
            )
            // Three in a line show a white heart.
            if (Morris.inLine(game.board, i)) drawCircle(Color.White, radius * 0.2f, at(i))
            if (game.selected == i) drawCircle(
                Color.White,
                radius * 1.25f,
                at(i),
                style = Stroke(3.dp.toPx())
            )
            if (i in takable) drawCircle(
                Color(0xFFFF4D5E),
                radius * 1.25f,
                at(i),
                style = Stroke(3.dp.toPx())
            )
        }
    }
}
