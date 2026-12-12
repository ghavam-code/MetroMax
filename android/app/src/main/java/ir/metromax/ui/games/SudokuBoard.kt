package ir.metromax.ui.games

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import ir.metromax.games.SudokuDuel
import ir.metromax.util.format.persianDigits

/** The 9x9 grid; the boxes are set apart by wider gaps. The digits fill their cells, whatever the phone's font size. */
@Composable
internal fun SudokuBoard(duel: SudokuDuel, selected: Int?, onSelect: (Int) -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(BoardLine)
            .padding(3.dp),
    ) {
        val digit = with(LocalDensity.current) { (maxWidth / 9 * 0.52f).toSp() }
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            for (r in 0..8) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = if (r == 2 || r == 5) 2.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    for (c in 0..8) {
                        val cell = r * 9 + c
                        val value = duel.board[cell]
                        val owner = duel.owner[cell]
                        val near = selected != null && (selected / 9 == r || selected % 9 == c)
                        val wrong = duel.lastCell == cell && !duel.lastRight
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(end = if (c == 2 || c == 5) 2.dp else 0.dp)
                                .background(
                                    when {
                                        selected == cell -> duel.turn.color.copy(alpha = 0.45f)
                                            .compose(BoardGround)

                                        wrong -> Color(0xFF6E2330)
                                        near -> Color(0xFF262932)
                                        else -> BoardGround
                                    },
                                )
                                .clickable(enabled = value == 0 && !duel.over) { onSelect(cell) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (value != 0) {
                                Text(
                                    persianDigits(value), fontSize = digit, maxLines = 1,
                                    // The line is as tall as the digit needs, not the page's (which grows with the phone's font).
                                    style = LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified),
                                    color = owner?.color ?: Color(0xFFE9E9EE),
                                    fontWeight = if (owner == null) FontWeight.Medium else FontWeight.Black,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** [this] (see-through) laid over [ground]. */
private fun Color.compose(ground: Color): Color = Color(
    red = red * alpha + ground.red * (1 - alpha),
    green = green * alpha + ground.green * (1 - alpha),
    blue = blue * alpha + ground.blue * (1 - alpha),
)

/** The digits to put, wrapping when they do not fit side by side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DigitPad(enabled: Boolean, onDigit: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (d in 1..9) {
            Button(
                onClick = { onDigit(d) }, enabled = enabled, shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 52.dp),
            ) {
                Text(
                    persianDigits(d),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}
