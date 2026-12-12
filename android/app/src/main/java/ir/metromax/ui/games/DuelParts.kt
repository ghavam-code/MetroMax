package ir.metromax.ui.games

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.games.Player
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.util.format.persianDigits

/** The players' colours on the dark boards: yellow and blue, told apart in both themes. */
internal val Player.color: Color get() = if (this == Player.FIRST) MetroYellow else SecondPlayerBlue

internal val SecondPlayerBlue = Color(0xFF3FA9FF)

/** The board's own dark ground, the same in both themes. */
internal val BoardGround = Color(0xFF17181C)
internal val BoardLine = Color(0xFF5A5D66)

@Composable
internal fun playerName(p: Player): String =
    stringResource(R.string.duel_player, persianDigits(if (p == Player.FIRST) 1 else 2))

/** Both players with their numbers; the one whose turn it is stands out. */
@Composable
internal fun ScoreBar(first: String, second: String, turn: Player?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlayerChip(Player.FIRST, first, turn == Player.FIRST, Modifier.weight(1f))
        PlayerChip(Player.SECOND, second, turn == Player.SECOND, Modifier.weight(1f))
    }
}

@Composable
private fun PlayerChip(player: Player, detail: String, active: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (active) player.color else MaterialTheme.colorScheme.surfaceContainer)
            .border(2.dp, player.color, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val ink = if (active) BoardInk else MaterialTheme.colorScheme.onSurface
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(if (active) BoardInk else player.color, CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                playerName(player),
                style = MaterialTheme.typography.titleSmall,
                color = ink,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium,
            color = ink,
            textAlign = TextAlign.Center
        )
    }
}

/** What happens now: whose turn, who won. */
@Composable
internal fun StatusLine(text: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(
        text,
        Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleMedium,
        color = color,
        textAlign = TextAlign.Center,
        fontWeight = FontWeight.Bold
    )
}
