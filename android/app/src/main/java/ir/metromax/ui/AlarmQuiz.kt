package ir.metromax.ui


import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.components.ActionRow
import ir.metromax.util.format.persianDigits
import kotlin.Char
import kotlin.Int
import kotlin.String
import kotlin.Unit
import kotlin.collections.List
import kotlin.collections.listOf
import kotlin.collections.map
import kotlin.collections.random
import kotlin.collections.shuffled
import kotlin.collections.toTypedArray
import kotlin.map
import kotlin.random.Random
import kotlin.sequences.map
import kotlin.text.map
import kotlin.text.plus

/** A sum of two one-digit numbers with two answers; a wrong one brings the next question. */
@Composable
internal fun Quiz(onSolved: () -> Unit) {
    var round by remember { mutableIntStateOf(0) }
    var wrong by remember { mutableStateOf(false) }
    val question = remember(round) { QuizQuestion.next() }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.alarm_quiz_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        // Digits and the sign stay left-to-right, as a sum reads.
        Text(
            Char(0x2066) + persianDigits(question.a) + " " + question.op + " " + persianDigits(
                question.b
            ) + " = " + stringResource(R.string.quiz_equals) + Char(0x2069),
            style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(18.dp))
        // Side by side; one under the other when a large font would not let the numbers fit.
        ActionRow(
            *question.choices.map { value ->
                @Composable { m: Modifier ->
                    Button(
                        onClick = {
                            if (value == question.answer) onSolved() else {
                                wrong = true; round++
                            }
                        },
                        modifier = m.heightIn(min = 72.dp),
                    ) {
                        Text(
                            persianDigits(value),
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1
                        )
                    }
                }
            }.toTypedArray(),
            minWidth = 80.dp, spacing = 14.dp,
        )
        if (wrong) {
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.alarm_quiz_wrong),
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private class QuizQuestion(
    val a: Int,
    val op: String,
    val b: Int,
    val answer: Int,
    val choices: List<Int>
) {
    companion object {
        fun next(): QuizQuestion {
            val op = listOf("+", "−", "×").random()
            // A product with 1 would be no question at all.
            val low = if (op == "×") 2 else 1
            var a = Random.nextInt(low, 10)
            var b = Random.nextInt(low, 10)
            if (op == "−" && b > a) {
                val t = a; a = b; b = t
            }
            val answer = when (op) {
                "+" -> a + b; "−" -> a - b; else -> a * b
            }
            // The wrong answer is close enough to look possible, never equal, never negative.
            var wrong: Int
            do {
                wrong = answer + listOf(-3, -2, -1, 1, 2, 3).random()
            } while (wrong < 0 || wrong == answer)
            return QuizQuestion(a, op, b, answer, listOf(answer, wrong).shuffled())
        }
    }
}
