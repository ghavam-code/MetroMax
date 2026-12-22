package ir.metromax.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.ui.components.withFont
import ir.metromax.util.format.persianDigits

/** One column: its value, the [label] written under it and its [name] in full for the screen reader. */
internal data class ChartColumn(val value: Int, val label: String, val name: String = label)

/**
 * Columns from one baseline in one hue (a single measure), each with its number on top and its name in full under
 * it. A name wider than its column is written upright; more columns than fit scroll sideways, showing the latest.
 */
@Composable
internal fun ColumnChart(
    columns: List<ChartColumn>,
    color: Color = MaterialTheme.colorScheme.primary,
    showZeros: Boolean = true
) {
    val spoken = columns.filter { it.value > 0 }
        .joinToString(stringResource(R.string.list_comma_join)) { "${it.name}: ${persianDigits(it.value)}" }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall
    val density = LocalDensity.current
    // The widest single word of the names: it decides whether they fit lying down.
    val widest = remember(columns, style, density) {
        with(density) {
            (columns.flatMap { it.label.split(' ') }
                .maxOfOrNull { measurer.measure(it, style).size.width } ?: 0).toDp()
        }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = spoken }) {
        val least = MIN_SLOT.withFont()
        val scrolls = least * columns.size > maxWidth
        val slot = if (scrolls) least else maxWidth / columns.size.coerceAtLeast(1)
        val upright = widest + GAP > slot
        if (scrolls) {
            val scroll = rememberScrollState()
            // The start of the row is the oldest: the latest days are what is looked for.
            LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
            Columns(columns, slot, upright, color, showZeros, Modifier.horizontalScroll(scroll))
        } else {
            Columns(columns, slot, upright, color, showZeros, Modifier)
        }
    }
}

@Composable
private fun Columns(
    columns: List<ChartColumn>,
    slot: Dp,
    upright: Boolean,
    color: Color,
    showZeros: Boolean,
    modifier: Modifier
) {
    val most = (columns.maxOfOrNull { it.value } ?: 0).coerceAtLeast(1)
    Column(modifier) {
        // The bars and their numbers stand on one baseline.
        Row(verticalAlignment = Alignment.Bottom) {
            columns.forEach { c ->
                Column(Modifier.width(slot), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (c.value > 0 || showZeros) Text(
                        persianDigits(c.value),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Box(
                        Modifier
                            .padding(top = 2.dp)
                            .width(if (slot > BAR_WIDEST + GAP) BAR_WIDEST else slot - GAP)
                            // A column without a value still shows its place on the baseline.
                            .height(if (c.value == 0) 2.dp else PLOT * (c.value.toFloat() / most))
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(
                                when {
                                    c.value == 0 -> MaterialTheme.colorScheme.outlineVariant
                                    c.value == most -> color
                                    else -> color.copy(alpha = 0.55f)
                                }
                            ),
                    )
                }
            }
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            columns.forEach { c ->
                Box(Modifier.width(slot), contentAlignment = Alignment.TopCenter) {
                    Text(
                        c.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = if (upright) Modifier.upright() else Modifier,
                    )
                }
            }
        }
    }
}

/** Turns what it measures a quarter circle, and takes the room of the turned shape. */
private fun Modifier.upright(): Modifier = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints())
    layout(placeable.height, placeable.width) {
        val shift = (placeable.width - placeable.height) / 2
        placeable.placeWithLayer(-shift, shift) { rotationZ = -90f }
    }
}

private val PLOT = 110.dp
private val MIN_SLOT = 22.dp
private val BAR_WIDEST = 34.dp
private val GAP = 4.dp

/** A name, its number and a thin bar against the largest, in [color] (a line's own colour where the row is a line). */
@Composable
internal fun BarRow(
    label: String,
    value: String,
    fraction: Float,
    color: Color = MaterialTheme.colorScheme.primary
) {
    Column(Modifier
        .fillMaxWidth()
        .padding(vertical = 5.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.titleSmall)
        }
        Box(
            Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color)
            )
        }
    }
}
