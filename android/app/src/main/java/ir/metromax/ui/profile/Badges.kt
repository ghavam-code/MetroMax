package ir.metromax.ui.profile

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.data.settings.shownTitle
import ir.metromax.profile.Avatar
import ir.metromax.profile.Rank
import ir.metromax.profile.Rarity
import ir.metromax.ui.components.rememberPulse
import ir.metromax.util.format.persianDigits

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
        modifier
            .size(size)
            .clip(shape)
            .background(Brush.radialGradient(listOf(lerp(back, light, 0.25f), back)))
            .border(size * 0.045f, Brush.linearGradient(listOf(light, deep, light)), shape)
            .drawWithContent {
                drawContent()
                if (gleams) {
                    // Read here, while drawing: the gleam redraws the card, it never recomposes it.
                    val x = this.size.width * (gleamPhase.value * 3f - 1f)
                    drawRect(
                        Brush.linearGradient(
                            listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.28f),
                                Color.Transparent
                            ),
                            start = Offset(x - this.size.width * 0.3f, 0f),
                            end = Offset(x + this.size.width * 0.3f, this.size.height),
                        )
                    )
                }
                if (dim) drawRect(Color.Black.copy(alpha = 0.45f))
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(avatar.image),
            avatar.shownTitle(),
            Modifier
                .fillMaxSize()
                .padding(size * 0.12f)
        )
        if (avatar.emblem != 0) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(size * 0.05f)
                    .size(size * 0.36f)
                    .background(Color(0xCC000000), CircleShape)
                    .border(1.dp, light, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Image(painterResource(avatar.emblem), null, Modifier.padding(size * 0.04f)) }
        }
    }
}

/**
 * The medal of one of the 100 ranks: its own image, with the rank's number on a ribbon at the foot. A rank not reached
 * yet is shown grey and faded.
 */
@Composable
fun RankEmblem(rank: Rank, size: Dp, modifier: Modifier = Modifier, locked: Boolean = false) {
    val (a, b) = rank.tier.colors
    val deep = Color(a)
    val light = Color(b)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Image(
            painterResource(rank.medal), null, Modifier.fillMaxSize(),
            alpha = if (locked) 0.45f else 1f,
            colorFilter = if (locked) ColorFilter.colorMatrix(ColorMatrix().apply {
                setToSaturation(
                    0f
                )
            }) else null,
        )
        // Number ribbon on the foot of the medal.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .offset(y = size * 0.01f)
                .clip(RoundedCornerShape(size * 0.08f))
                .background(Brush.horizontalGradient(listOf(deep, lerp(deep, light, 0.5f), deep)))
                .border(1.dp, light, RoundedCornerShape(size * 0.08f))
                .padding(horizontal = size * 0.08f),
        ) {
            val fs = (size.value * 0.15f).sp
            // Tight line box: the ribbon hugs the number at every size.
            Text(
                persianDigits(rank.level), color = Color.White, fontWeight = FontWeight.Black,
                style = TextStyle(
                    fontSize = fs,
                    lineHeight = fs,
                    lineHeightStyle = LineHeightStyle(
                        LineHeightStyle.Alignment.Center,
                        LineHeightStyle.Trim.Both
                    )
                ),
                modifier = Modifier.padding(vertical = size * 0.01f)
            )
        }
    }
}
