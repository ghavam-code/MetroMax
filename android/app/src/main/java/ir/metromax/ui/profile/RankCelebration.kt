package ir.metromax.ui.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ir.metromax.R
import ir.metromax.data.settings.shownTitle
import ir.metromax.profile.Rank
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.OnBoard
import ir.metromax.util.format.persianDigits
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class Spark(val burst: Int, val angle: Float, val speed: Float, val color: Color)
private class Burst(val x: Float, val y: Float, val start: Float)

/**
 * A new rank: fireworks over the whole screen for a few seconds, the new emblem and title, and a
 * button. The animation runs a fixed time and then stops drawing (no endless animation).
 */
@Composable
internal fun RankCelebration(rank: Rank, onDone: () -> Unit) {
    val colors = remember(rank) {
        listOf(
            Color(rank.tier.colors.second),
            Color(0xFFFFD000),
            Color(0xFFFF5252),
            Color(0xFF40C4FF),
            Color(0xFF69F0AE),
            Color.White
        )
    }
    val bursts = remember {
        List(BURSTS) { i ->
            Burst(
                0.15f + Random.nextFloat() * 0.7f,
                0.12f + Random.nextFloat() * 0.45f,
                i * BURST_EVERY_S
            )
        }
    }
    val sparks = remember {
        List(BURSTS * SPARKS) { i ->
            Spark(
                i / SPARKS,
                Random.nextFloat() * 6.2832f,
                0.35f + Random.nextFloat() * 0.65f,
                colors[Random.nextInt(colors.size)]
            )
        }
    }
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (seconds < TOTAL_S) seconds = (withFrameNanos { it } - start) / 1e9f
    }

    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(BoardBg.copy(alpha = 0.94f)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                if (seconds >= TOTAL_S) return@Canvas
                val reach = size.minDimension * 0.42f
                for (s in sparks) {
                    val b = bursts[s.burst]
                    val t = (seconds - b.start) / LIFE_S
                    if (t !in 0f..1f) continue
                    // Fast at first, slowing, and sinking a little: a firework's spark.
                    val d = reach * s.speed * (1f - (1f - t) * (1f - t))
                    val p = Offset(
                        b.x * size.width + cos(s.angle) * d,
                        b.y * size.height + sin(s.angle) * d + reach * 0.25f * t * t
                    )
                    drawCircle(
                        s.color.copy(alpha = 1f - t),
                        radius = (3.5f - 2f * t) * density,
                        center = p
                    )
                }
            }
            Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(R.string.rank_up_cheer),
                    style = MaterialTheme.typography.displaySmall,
                    color = Color(0xFFFFD000),
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(14.dp))
                RankEmblem(rank, 170.dp)
                Spacer(Modifier.height(12.dp))
                Text(
                    rank.shownTitle(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color(rank.tier.colors.second),
                    textAlign = TextAlign.Center
                )
                Text(
                    stringResource(
                        R.string.rank_of_100_tier,
                        persianDigits(rank.level),
                        rank.tier.shownTitle()
                    ),
                    style = MaterialTheme.typography.titleMedium, color = OnBoard
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = onDone) { Text(stringResource(R.string.rank_up_ok)) }
            }
        }
    }
}

private const val BURSTS = 9
private const val SPARKS = 44
private const val BURST_EVERY_S = 0.45f
private const val LIFE_S = 1.6f
private const val TOTAL_S = BURSTS * BURST_EVERY_S + LIFE_S
