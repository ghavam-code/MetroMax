package ir.metromax.ui.online

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.online.OnlineCell

private const val NUMBER_WIDTH_DP = 64
private const val CELL_WIDTH_DP = 180
private const val BORDER_WIDTH_DP = 1
private const val CELL_PADDING_DP = 12
private const val DIALOG_HEIGHT_DP = 400

/** Aligns fixed-width cells through one shared horizontal position, including in the RTL screen. */
@Composable
internal fun GridRow(
    names: List<String>,
    rowNumber: String,
    values: List<OnlineCell>,
    scroll: ScrollState,
    header: Boolean = false,
    alternate: Boolean = false,
    onCell: (String, String) -> Unit,
) {
    val background = when {
        header -> MaterialTheme.colorScheme.secondaryContainer
        alternate -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surface
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)) {
            Text(
                rowNumber,
                modifier = Modifier
                    .width(NUMBER_WIDTH_DP.dp)
                    .background(background)
                    .border(BORDER_WIDTH_DP.dp, MaterialTheme.colorScheme.outlineVariant)
                    .padding(CELL_PADDING_DP.dp),
                maxLines = 1,
            )
            names.forEachIndexed { index, name ->
                Text(
                    values[index].preview,
                    modifier = Modifier
                        .width(CELL_WIDTH_DP.dp)
                        .background(background)
                        .border(BORDER_WIDTH_DP.dp, MaterialTheme.colorScheme.outlineVariant)
                        .clickable { onCell(name, values[index].text) }
                        .padding(CELL_PADDING_DP.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

/** Keeps complete values selectable and scrollable without changing their grid previews. */
@Composable
internal fun CellDialog(column: String, value: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(column) },
        text = {
            SelectionContainer {
                Text(value,
                    Modifier
                        .heightIn(max = DIALOG_HEIGHT_DP.dp)
                        .verticalScroll(rememberScrollState())
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.online_data_close)) } },
    )
}
