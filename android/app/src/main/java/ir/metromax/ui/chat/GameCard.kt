package ir.metromax.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.scale
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.res.stringArrayResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.quiz.Game
import ir.metromax.quiz.GameRounds
import ir.metromax.quiz.GameState
import ir.metromax.quiz.QuizQuestion
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardInkSoft
import ir.metromax.ui.theme.BoardTrack
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.persianDigits

private fun Game.label(): Int = when (this) {
    Game.QUESTIONS -> R.string.game_questions
    Game.WORDS -> R.string.game_words
    Game.MATH -> R.string.game_math
    Game.PROVERBS -> R.string.game_proverbs
    Game.PATTERNS -> R.string.game_patterns
    Game.COLORS -> R.string.game_colors
    Game.TRUE_FALSE -> R.string.game_true_false
}

/**
 * The room's game: a 6 s vote between the three games (a tie votes again among the tied ones),
 * then three rounds of 10 s, then the vote again.
 */
@Composable
fun GameCard(vm: ChatViewModel, totalPoints: Int, canPlay: Boolean = true) {
    val frame by vm.game.collectAsStateWithLifecycle()
    val (state, now) = frame?.let { it.state to it.now } ?: run {
        // No game running: one button starts it (it stops again after 3 min away or 5 min of not playing).
        Card(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            colors = CardDefaults.cardColors(containerColor = BoardBg),
            border = BorderStroke(2.dp, MetroYellow),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.chat_section_group),
                        style = MaterialTheme.typography.titleMedium,
                        color = OnBoard
                    )
                    Text(
                        stringResource(R.string.quiz_total, persianDigits(totalPoints)),
                        style = MaterialTheme.typography.labelSmall,
                        color = OnBoardMuted
                    )
                }
                Button(
                    onClick = vm::startGame,
                    enabled = canPlay
                ) { Text(stringResource(R.string.game_start)) }
            }
        }
        return
    }

    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = BoardBg),
        border = BorderStroke(2.dp, MetroYellow),
    ) {
        Column(Modifier.padding(14.dp)) {
            when (state) {
                is GameState.Voting -> Voting(state, now, vm::voteGame)
                is GameState.Playing -> Playing(state, now, vm::answerGame)
            }
            val players = stringArrayResource(R.array.room_bot_names)
            frame?.picks?.forEachIndexed { index, choice ->
                val name = players[index]
                val label = when (state) {
                    is GameState.Voting -> name + " · " + stringResource(state.candidates[choice].label())
                    is GameState.Playing -> stringResource(R.string.chat_auto_answer, name, persianDigits(choice + 1))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BotBadge(BoardAccent)
                    Text(label, color = OnBoardMuted, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.quiz_total, persianDigits(totalPoints)),
                style = MaterialTheme.typography.labelSmall,
                color = OnBoardMuted
            )
        }
    }
}

@Composable
private fun Voting(state: GameState.Voting, now: Long, onVote: (Game) -> Unit) {
    val left = ((state.endsAt - now + 999) / 1000).toInt().coerceIn(0, 6)
    Header(stringResource(if (state.revote) R.string.game_revote else R.string.game_vote), left)
    Timer((state.endsAt - now).coerceAtLeast(0) / GameRounds.VOTE_MS.toFloat())
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        state.candidates.forEach { game ->
            val mine = state.myVote == game
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (mine) MetroYellow.copy(alpha = 0.35f) else BoardInkSoft)
                    .clickable { onVote(game) }
                    .padding(horizontal = 6.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(game.label()),
                    color = OnBoard,
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center
                )
                Text(
                    persianDigits(state.votes[game] ?: 0),
                    color = BoardAccent,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }
    }
}

@Composable
private fun Playing(state: GameState.Playing, now: Long, onAnswer: (Int) -> Unit) {
    val q = state.question
    val reveal = now >= state.endsAt
    val left = ((state.endsAt - now + 999) / 1000).toInt().coerceIn(0, 10)
    Header(
        stringResource(state.game.label()) + " • " + stringResource(
            R.string.game_round,
            persianDigits(state.round),
            persianDigits(GameRounds.COUNT)
        ),
        left,
    )
    Timer(if (reveal) 0f else (state.endsAt - now) / GameRounds.ANSWER_MS.toFloat())
    Spacer(Modifier.height(10.dp))
    Text(q.text, style = MaterialTheme.typography.titleMedium, color = OnBoard)
    q.focus?.let {
        Spacer(Modifier.height(6.dp))
        Text(
            persianDigits(it), style = MaterialTheme.typography.headlineMedium,
            color = q.focusColor?.let { c -> Color(c.toInt()) } ?: BoardAccent,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
    Spacer(Modifier.height(8.dp))
    q.options.chunked(2).forEachIndexed { rowIndex, row ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            row.forEachIndexed { j, option ->
                val i = rowIndex * 2 + j
                val chosen = state.myAnswer == i
                val bg = when {
                    reveal && i == q.correct -> Color(0xFF2E7D32)
                    reveal && chosen -> Color(0xFFC62828)
                    chosen -> MetroYellow.copy(alpha = 0.35f)
                    else -> BoardInkSoft
                }
                androidx.compose.runtime.key(state.endsAt, i) {
                    val tint = animateColorAsState(bg, label = "answer").value
                    val scale = animateFloatAsState(if (chosen) 0.96f else 1f, label = "selection").value
                    Row(
                        Modifier.weight(1f).scale(scale).clip(RoundedCornerShape(12.dp))
                            .background(tint)
                            .clickable(enabled = state.myAnswer == null && !reveal) { onAnswer(i) }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(persianDigits(i + 1), color = BoardBg, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.background(if (chosen) MetroYellow else OnBoard,
                                RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
                        Text(persianDigits(option), color = OnBoard, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        when {
            reveal && state.myAnswer == q.correct -> pluralStringResource(
                R.plurals.quiz_won,
                QuizQuestion.share(1),
                persianDigits(QuizQuestion.share(1))
            )

            reveal && state.myAnswer != null -> stringResource(R.string.quiz_lost)
            reveal -> stringResource(R.string.game_no_answer)
            state.myAnswer != null -> stringResource(R.string.quiz_answered)
            else -> pluralStringResource(
                R.plurals.quiz_rules,
                QuizQuestion.POOL,
                persianDigits(QuizQuestion.POOL),
            )
        } + " • " + stringResource(
            R.string.game_score,
            persianDigits(state.score),
            persianDigits(GameRounds.COUNT)
        ),
        style = MaterialTheme.typography.labelSmall, color = OnBoardMuted,
    )
}

@Composable
private fun Header(title: String, secondsLeft: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = BoardAccent,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            pluralStringResource(R.plurals.quiz_seconds_left, secondsLeft, persianDigits(secondsLeft)),
            style = MaterialTheme.typography.labelMedium,
            color = OnBoardMuted
        )
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun Timer(fraction: Float) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        color = BoardAccent, trackColor = BoardTrack, gapSize = 0.dp, drawStopIndicator = {},
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape),
    )
}
