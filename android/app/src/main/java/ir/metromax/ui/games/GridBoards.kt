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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import ir.metromax.games.DotLine
import ir.metromax.games.DotsAndBoxes
import ir.metromax.games.Reversi

private fun Modifier.ground(padding: Int) =
    fillMaxWidth()
        .aspectRatio(1f)
        .clip(RoundedCornerShape(18.dp))
        .background(BoardGround)
        .padding(padding.dp)

/** The 8x8 board: round pieces in the players' colours; the places the player on turn may use are ringed. */
@Composable
internal fun ReversiBoard(game: Reversi, onTap: (Int) -> Unit) {
    val tap by rememberUpdatedState(onTap)
    Canvas(
        Modifier
            .ground(8)
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val cell = size.width / Reversi.SIDE.toFloat()
                    val col = (p.x / cell).toInt().coerceIn(0, Reversi.SIDE - 1)
                    val row = (p.y / cell).toInt().coerceIn(0, Reversi.SIDE - 1)
                    tap(row * Reversi.SIDE + col)
                }
            },
    ) {
        val cell = size.width / Reversi.SIDE
        val gap = 1.5.dp.toPx()
        val moves = game.moves()
        for (i in 0 until Reversi.CELLS) {
            val corner = Offset((i % Reversi.SIDE) * cell + gap, (i / Reversi.SIDE) * cell + gap)
            drawRoundRect(
                Color(0xFF242A38),
                corner,
                Size(cell - 2 * gap, cell - 2 * gap),
                CornerRadius(cell * 0.14f)
            )
            val centre = Offset((i % Reversi.SIDE + 0.5f) * cell, (i / Reversi.SIDE + 0.5f) * cell)
            val piece = game.board[i]
            if (piece != null) {
                drawCircle(
                    Color.Black.copy(alpha = 0.4f),
                    cell * 0.36f,
                    centre + Offset(0f, 2.dp.toPx())
                )
                drawCircle(piece.color, cell * 0.36f, centre)
                if (game.lastCell == i) drawCircle(Color.White, cell * 0.12f, centre)
            } else if (i in moves) {
                drawCircle(
                    game.turn.color.copy(alpha = 0.9f),
                    cell * 0.15f,
                    centre,
                    style = Stroke(2.dp.toPx())
                )
            }
        }
    }
}

/** The dots and the lines between them; a closed box fills with its owner's colour. A tap draws the nearest line. */
@Composable
internal fun DotsBoard(game: DotsAndBoxes, onDraw: (DotLine) -> Unit) {
    val draw by rememberUpdatedState(onDraw)
    val state by rememberUpdatedState(game)
    Canvas(
        Modifier
            .ground(18)
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val step = size.width / state.size.toFloat()
                    fun middle(l: DotLine) =
                        if (l.across) Offset(
                            (l.col + 0.5f) * step,
                            l.row * step
                        ) else Offset(l.col * step, (l.row + 0.5f) * step)

                    val nearest = state.allLines().filterNot { it in state.lines }
                        .minByOrNull { (middle(it) - p).getDistance() }
                        ?: return@detectTapGestures
                    if ((middle(nearest) - p).getDistance() <= step * 0.55f) draw(nearest)
                }
            },
    ) {
        val step = size.width / game.size
        fun dot(row: Int, col: Int) = Offset(col * step, row * step)
        val inset = 4.dp.toPx()
        game.boxes.forEachIndexed { i, owner ->
            if (owner == null) return@forEachIndexed
            val corner = dot(i / game.size, i % game.size) + Offset(inset, inset)
            drawRoundRect(
                owner.color.copy(alpha = 0.55f),
                corner,
                Size(step - 2 * inset, step - 2 * inset),
                CornerRadius(step * 0.16f)
            )
        }
        for (line in game.allLines()) {
            val from = dot(line.row, line.col)
            val to = if (line.across) dot(line.row, line.col + 1) else dot(line.row + 1, line.col)
            val owner = game.lines[line]
            if (owner == null) drawLine(
                BoardLine.copy(alpha = 0.35f),
                from,
                to,
                2.dp.toPx(),
                StrokeCap.Round
            )
            else drawLine(owner.color, from, to, 7.dp.toPx(), StrokeCap.Round)
        }
        for (r in 0..game.size) for (c in 0..game.size) drawCircle(
            Color(0xFFE9E9EE),
            5.dp.toPx(),
            dot(r, c)
        )
    }
}
