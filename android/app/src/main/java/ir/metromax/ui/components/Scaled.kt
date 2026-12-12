package ir.metromax.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Pieces whose size follows the phone's font size. A disc or badge of a fixed size with text in it is cut off once
 * the person picks a large font (up to 200 % on recent Android); these grow with the text instead.
 */

/** How much larger than normal the person's font is (1 at normal or smaller, at most 2). */
val fontGrowth: Float
    @Composable @ReadOnlyComposable get() = LocalDensity.current.fontScale.coerceIn(1f, 2f)

/** [this] size grown with the font, for boxes that hold text. */
@Composable
@ReadOnlyComposable
fun Dp.withFont(): Dp = this * fontGrowth

/**
 * A small coloured disc (or [shape]) with a number or short text in the middle: steps, line numbers, counters.
 * At least [size] across, more when the font is large or the text long.
 */
@Composable
fun TextDisc(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    textColor: Color = Color.White,
    shape: Shape = CircleShape,
) {
    val side = size.withFont()
    Box(
        modifier
            .defaultMinSize(minWidth = side, minHeight = side)
            .background(color, shape)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = textColor,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** A dot that stays the same size: purely visual marks (no text) never need to grow. */
@Composable
fun Dot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(modifier
        .size(size)
        .background(color, CircleShape))
}

/**
 * Buttons side by side while each gets at least [minWidth] (grown with the font); otherwise one under the other at
 * full width. Their labels can then wrap instead of being cut. Each action gets the modifier it must use.
 */
@Composable
fun ActionRow(
    vararg actions: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    minWidth: Dp = 112.dp,
    spacing: Dp = 8.dp,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val need = minWidth.withFont() * actions.size + spacing * (actions.size - 1)
        if (maxWidth >= need) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = Alignment.CenterVertically
            ) {
                actions.forEach { it(Modifier.weight(1f)) }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
                actions.forEach { it(Modifier.fillMaxWidth()) }
            }
        }
    }
}

/**
 * A full-screen page whose content is centred when it fits and scrolls when it does not (a large font on a small
 * phone): a plain centred Column cuts its last lines off instead.
 */
@Composable
fun CenteredPage(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(32.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    verticalArrangement: Arrangement.Vertical = Arrangement.Center,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(contentPadding),
            horizontalAlignment = horizontalAlignment,
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}
