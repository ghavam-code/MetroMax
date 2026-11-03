package ir.metroyab.ui.profile

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metroyab.profile.Avatar
import ir.metroyab.ui.components.rememberPulse
import ir.metroyab.profile.Rank
import ir.metroyab.profile.Rarity
import ir.metroyab.ui.format.persianDigits
import kotlin.math.cos
import kotlin.math.sin

private val GLEAM_MIN_SIZE = 80.dp

/** Frame colours per rarity: ring gradient and the card behind the figure. */
private fun rarityColors(r: Rarity): Triple<Color, Color, Color> = when (r) {
    Rarity.COMMON -> Triple(Color(0xFF9E9E9E), Color(0xFFE0E0E0), Color(0xFF2B2B2B))
    Rarity.RARE -> Triple(Color(0xFF1565C0), Color(0xFF64B5F6), Color(0xFF0E2238))
    Rarity.EPIC -> Triple(Color(0xFF6A1B9A), Color(0xFFE040FB), Color(0xFF26102E))
    Rarity.LEGENDARY -> Triple(Color(0xFFB8860B), Color(0xFFFFE27A), Color(0xFF2E2208))
}

/**
 * An avatar on its rarity card: gradient rim, dark glow behind the 3D figure, the hero's
 * emblem in the corner; legendary ones get a slowly moving gleam.
 */
@Composable
fun AvatarView(avatar: Avatar, size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val (deep, light, back) = rarityColors(avatar.group.rarity)
    val shape = RoundedCornerShape(size * 0.28f)
    val legendary = avatar.group.rarity == Rarity.LEGENDARY
    // The gleam sweeps across big legendary cards only (the profile header), at a low rate;
    // a grid of dozens of small cards animating all the time would keep the screen redrawing.
    val gleamPhase = rememberPulse(legendary && size >= GLEAM_MIN_SIZE, periodMs = 3_200, fps = 12)
    val gleams = legendary && size >= GLEAM_MIN_SIZE
    Box(
        modifier.size(size).clip(shape)
            .background(Brush.radialGradient(listOf(lerp(back, light, 0.25f), back)))
            .border(size * 0.045f, Brush.linearGradient(listOf(light, deep, light)), shape)
            .drawWithContent {
                drawContent()
                if (gleams) {
                    // Read here, while drawing: the gleam redraws the card, it never recomposes it.
                    val x = this.size.width * (gleamPhase.value * 3f - 1f)
                    drawRect(Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.28f), Color.Transparent),
                        start = Offset(x - this.size.width * 0.3f, 0f), end = Offset(x + this.size.width * 0.3f, this.size.height),
                    ))
                }
                if (dim) drawRect(Color.Black.copy(alpha = 0.45f))
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(avatar.image), avatar.title, Modifier.fillMaxSize().padding(size * 0.12f))
        if (avatar.emblem != 0) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(size * 0.05f).size(size * 0.36f)
                    .background(Color(0xCC000000), CircleShape).border(1.dp, light, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Image(painterResource(avatar.emblem), null, Modifier.padding(size * 0.04f)) }
        }
    }
}

/**
 * The emblem of one of the 100 ranks. All differ: the tier's own trophy and colours, the
 * colours shifting with the step inside the tier, a ring of [Rank.step] lit pips, one to
 * five stars, the number on a ribbon, and a laurel on the tier's tenth rank.
 */
@Composable
fun RankEmblem(rank: Rank, size: Dp, modifier: Modifier = Modifier, locked: Boolean = false) {
    val (a, b) = rank.tier.colors
    val shift = (rank.step - 1) / 9f
    val deep = lerp(Color(a), Color.Black, 0.15f * (1 - shift))
    val light = lerp(Color(b), Color.White, 0.25f * shift)
    val stars = (rank.step + 1) / 2
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = this.size.minDimension / 2
            // Laurel for the last rank of a tier.
            if (rank.step == 10) {
                for (side in listOf(-1f, 1f)) for (i in 0 until 7) {
                    val ang = Math.toRadians((110 + i * 20.0) * side + 90).toFloat()
                    val p = Offset(c.x + cos(ang) * r * 0.93f, c.y + sin(ang) * r * 0.93f)
                    rotate(Math.toDegrees(ang.toDouble()).toFloat() + 90, p) {
                        drawOval(lerp(Color(0xFF2E7D32), light, 0.3f), topLeft = p - Offset(r * 0.06f, r * 0.12f), size = Size(r * 0.12f, r * 0.24f))
                    }
                }
            }
            // Disc with the tier's gradient and a metallic rim.
            drawCircle(Brush.radialGradient(listOf(light, deep), center = c - Offset(r * 0.25f, r * 0.3f), radius = r * 1.1f), r * 0.78f, c)
            drawCircle(Brush.sweepGradient(listOf(light, deep, light, deep, light)), r * 0.78f, c, style = Stroke(r * 0.07f))
            // Step pips around the disc.
            for (i in 0 until 10) {
                val ang = Math.toRadians(-90.0 + i * 36).toFloat()
                val p = Offset(c.x + cos(ang) * r * 0.66f, c.y + sin(ang) * r * 0.66f)
                drawCircle(if (i < rank.step) Color.White else Color.Black.copy(alpha = 0.35f), r * 0.045f, p)
            }
            // Stars above.
            for (i in 0 until stars) {
                val x = c.x + (i - (stars - 1) / 2f) * r * 0.24f
                drawPath(star(Offset(x, c.y - r * 0.9f), r * 0.11f), Color(0xFFFFD54F))
                drawPath(star(Offset(x, c.y - r * 0.9f), r * 0.11f), Color(0xFF8D6E00), style = Stroke(r * 0.015f))
            }
        }
        Image(painterResource(rank.tier.image), null, Modifier.size(size * 0.44f).offset(y = -size * 0.07f))
        // Number ribbon, on the disc's lower rim (clear of the trophy).
        Box(
            Modifier.align(Alignment.BottomCenter).offset(y = size * 0.01f)
                .clip(RoundedCornerShape(size * 0.08f)).background(Brush.horizontalGradient(listOf(deep, lerp(deep, light, 0.5f), deep)))
                .border(1.dp, light, RoundedCornerShape(size * 0.08f))
                .padding(horizontal = size * 0.08f),
        ) {
            val fs = (size.value * 0.15f).sp
            // Tight line box: the ribbon hugs the number at every size.
            Text(persianDigits(rank.level), color = Color.White, fontWeight = FontWeight.Black,
                style = TextStyle(fontSize = fs, lineHeight = fs, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)),
                modifier = Modifier.padding(vertical = size * 0.01f))
        }
        if (locked) Box(Modifier.fillMaxSize().clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)))
    }
}

private fun star(c: Offset, r: Float): Path = Path().apply {
    for (i in 0 until 10) {
        val rr = if (i % 2 == 0) r else r * 0.45f
        val ang = Math.toRadians(-90.0 + i * 36).toFloat()
        val p = Offset(c.x + cos(ang) * rr, c.y + sin(ang) * rr)
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}
