package ir.metroyab.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metroyab.R
import ir.metroyab.chat.ChatRoom
import ir.metroyab.quiz.QuizQuestion
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardInkSoft
import ir.metroyab.ui.theme.BoardTrack
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import kotlinx.coroutines.delay

/**
 * The train's challenge of the minute: answer within 45 s, then the right answer shows
 * and the points of the question are shared by those who got it right.
 */
@Composable
fun QuizCard(vm: MainViewModel, room: ChatRoom, answers: Map<Long, Int>, totalPoints: Int) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(500) }
    }
    val minute = now / 60_000
    val second = (now / 1000 % 60).toInt()
    val q = remember(room.id, minute) { vm.quizQuestion(room, minute) } ?: return
    val answered = answers[q.minute]
    val reveal = second >= QuizQuestion.ANSWER_SECONDS
    val left = (QuizQuestion.ANSWER_SECONDS - second).coerceAtLeast(0)

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = BoardBg),
        border = BorderStroke(2.dp, MetroYellow),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.tier_06), null, Modifier.size(28.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.quiz_title), style = MaterialTheme.typography.titleSmall, color = BoardAccent, modifier = Modifier.weight(1f))
                Text(
                    if (reveal) stringResource(R.string.quiz_next_in, persianDigits(60 - second))
                    else stringResource(R.string.quiz_seconds_left, persianDigits(left)),
                    style = MaterialTheme.typography.labelMedium, color = OnBoardMuted,
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { if (reveal) 1f else left / QuizQuestion.ANSWER_SECONDS.toFloat() },
                color = BoardAccent, trackColor = BoardTrack, gapSize = 0.dp, drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
            )
            Spacer(Modifier.height(10.dp))
            Text(q.text, style = MaterialTheme.typography.titleMedium, color = OnBoard)
            Spacer(Modifier.height(8.dp))
            q.options.chunked(2).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    row.forEachIndexed { j, option ->
                        val i = rowIndex * 2 + j
                        val chosen = answered == i
                        val bg = when {
                            reveal && i == q.correct -> Color(0xFF2E7D32)
                            reveal && chosen -> Color(0xFFC62828)
                            chosen -> MetroYellow.copy(alpha = 0.35f)
                            else -> BoardInkSoft
                        }
                        Text(
                            option, color = OnBoard, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(bg)
                                .clickable(enabled = answered == null && !reveal) { vm.answerQuiz(q, i) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    reveal && answered == q.correct -> stringResource(R.string.quiz_won, persianDigits(QuizQuestion.share(1)))
                    reveal && answered != null -> stringResource(R.string.quiz_lost)
                    answered != null -> stringResource(R.string.quiz_answered)
                    else -> stringResource(R.string.quiz_rules, persianDigits(QuizQuestion.POOL))
                } + " • " + stringResource(R.string.quiz_total, persianDigits(totalPoints)),
                style = MaterialTheme.typography.labelSmall, color = OnBoardMuted,
            )
        }
    }
}
