package ir.metroyab.ui.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** The seven rainbow colours the Pro badge walks through. */
private val Rainbow = listOf(
    Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFFFDD835), Color(0xFF43A047),
    Color(0xFF1E88E5), Color(0xFF3949AB), Color(0xFF8E24AA),
)

/** "PRO", changing to the next rainbow colour every 30 seconds (black on the home-screen icon). */
@Composable
fun ProBadge(modifier: Modifier = Modifier, fontSize: TextUnit = 11.sp) {
    val step by produceState(((System.currentTimeMillis() / STEP_MS) % Rainbow.size).toInt()) {
        while (true) {
            delay(STEP_MS - System.currentTimeMillis() % STEP_MS)
            value = (value + 1) % Rainbow.size
        }
    }
    val color by animateColorAsState(Rainbow[step], tween(1_500), label = "pro")
    Text(
        "PRO",
        color = if (color.luminance() > 0.5f) Color.Black else Color.White,
        fontSize = fontSize, fontWeight = FontWeight.Black,
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(color).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

private const val STEP_MS = 30_000L
